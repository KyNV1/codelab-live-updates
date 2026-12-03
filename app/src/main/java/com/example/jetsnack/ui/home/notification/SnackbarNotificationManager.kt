/*
 * Copyright 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.example.jetsnack.ui.home.notification

import android.app.Notification
import android.app.Notification.ProgressStyle
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.NotificationManager.IMPORTANCE_DEFAULT
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.jetsnack.R
import com.example.jetsnack.ui.MainActivity
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Quản lý notification theo dõi tiến trình đơn hàng của Jetsnack.
 *
 * Đây là phần "lõi" của codelab Android Live Updates. File chỉ sử dụng API
 * `Notification.ProgressStyle` — mẫu notification thanh tiến trình có từ Android 16
 * (API 36, tên mã "Baklava"). Nhờ mẫu này, đơn hàng đang giao có thể được hệ thống
 * "promote" để hiển thị nổi bật trên status bar và màn hình khoá.
 *
 * Luồng hoạt động:
 * 1. [initialize] tạo NotificationChannel (bắt buộc trước khi đăng notification).
 * 2. Người dùng bấm nút Checkout -> [start] được gọi.
 * 3. [start] lần lượt đẩy 5 trạng thái của [OrderState] lên CÙNG MỘT notification id,
 *    mỗi trạng thái cách nhau một khoảng `delay` (mili-giây).
 */
object SnackbarNotificationManager {
    /** Trình quản lý notification của hệ thống, lấy từ `Context.NOTIFICATION_SERVICE`. */
    private lateinit var notificationManager: NotificationManager

    /** Context cấp Application: dùng lâu dài, không gây rò rỉ (leak) Activity. */
    private lateinit var appContext: Context

    /**
     * Id của kênh (channel) thông báo.
     *
     * Phải trùng với channel tạo trong [initialize], nếu không notification sẽ không hiện.
     */
    const val CHANNEL_ID = "live_updates_channel_id"

    /** Tên kênh, hiển thị trong phần cài đặt thông báo của hệ thống. */
    private const val CHANNEL_NAME = "live_updates_channel_name"

    /**
     * Id cố định của notification đơn hàng.
     *
     * Cố ý dùng một id duy nhất cho mọi trạng thái: mỗi lần gọi
     * `NotificationManager.notify` với cùng id thì notification cũ được CẬP NHẬT
     * thay vì sinh thêm notification mới.
     */
    private const val NOTIFICATION_ID = 1234
    private const val LARGE_ICON_SIZE_PX = 256

    /**
     * Khởi tạo manager và đăng ký NotificationChannel.
     *
     * Từ Android 8.0 (API 26), mọi notification đều bắt buộc thuộc một channel.
     * Với Live Update điều này càng quan trọng, vì mức ưu tiên (importance) của
     * channel là một trong các yếu tố hệ thống dựa vào để quyết định có "promote"
     * notification hay không.
     *
     * @param context context cấp Application (không phải Activity).
     * @param notifManager instance NotificationManager do hệ thống cấp.
     */
    fun initialize(context: Context, notifManager: NotificationManager) {
        notificationManager = notifManager
        // IMPORTANCE_DEFAULT: hiện notification nhưng không kèm âm thanh / heads-up.
        val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, IMPORTANCE_DEFAULT)
        appContext = context
        // Gọi nhiều lần vẫn an toàn: channel trùng id + name sẽ được cập nhật, không tạo mới.
        notificationManager.createNotificationChannel(channel)
    }

    /**
     * 5 trạng thái của đơn hàng, chính là "kịch bản" của Live Update.
     *
     * Mỗi hằng số mang 2 thứ:
     * - `delay`: thời điểm (mili-giây, tính từ lúc gọi [start]) để đẩy trạng thái này lên.
     * - [buildNotification]: hàm dựng sẵn đối tượng `Notification` cho trạng thái đó.
     *
     * Các mốc delay tăng dần 0 -> 7s -> 13s -> 18s -> 21s, mô phỏng vòng đời một đơn
     * đồ ăn thật: đặt hàng, chuẩn bị, giao đi, sắp tới nơi, hoàn tất.
     */
    private enum class OrderState(val delay: Long) {
        /**
         * Bước 0 (0 giây): vừa bấm Checkout, đang gửi đơn tới cửa hàng.
         *
         * Ở bước này TIẾN ĐỘ CHƯA BIẾT nên thanh tiến trình chạy ở chế độ
         * "indeterminate" (chạy vô định, không có phần trăm cụ thể).
         */
        INITIALIZING(0) {
            @RequiresApi(Build.VERSION_CODES.BAKLAVA)
            override fun buildNotification(): Notification.Builder {
                return buildBaseNotification(appContext, INITIALIZING)
                    .setContentTitle("You order is being placed")
                    .setContentText("Confirming with bakery...")
                    // Short critical text: chuỗi rất ngắn mà hệ thống hiển thị trên
                    // chip (viên thuốc) ở status bar khi notification được promote.
                    .setShortCriticalText("Placing")
                    // setProgressIndeterminate(true) = thanh tiến trình chạy vô định.
                    .setStyle(buildBaseProgressStyle(INITIALIZING).setProgressIndeterminate(true))
            }
        },
        /**
         * Bước 1 (7 giây): bếp đang chuẩn bị món. Tiến độ 25%.
         */
        FOOD_PREPARATION(7000) {
            @RequiresApi(Build.VERSION_CODES.BAKLAVA)
            override fun buildNotification(): Notification.Builder {
                return buildBaseNotification(appContext, FOOD_PREPARATION)
                    .setContentTitle("Your order is being prepared")
                    .setContentText("Next step will be delivery")
                    .setShortCriticalText("Prepping")
                    // Large icon: ảnh minh hoạ món ăn, hiện ở góc phải notification.
                    .setLargeIcon(
                        IconCompat.createWithResource(
                            appContext, R.drawable.cupcake).toIcon(appContext))
                    // setProgress(25) = tô đầy 25% thanh tiến trình.
                    .setStyle(buildBaseProgressStyle(FOOD_PREPARATION).setProgress(25))
            }
        },
        /**
         * Bước 2 (13 giây): shipper đã lấy hàng và đang di chuyển. Tiến độ 50%.
         *
         * Đây là bước đầu tiên dùng `setProgressTrackerIcon`: một icon "cái túi"
         * chạy dọc theo thanh tiến trình để trực quan hoá vị trí hiện tại.
         */
        FOOD_ENROUTE(13000) {
            @RequiresApi(Build.VERSION_CODES.BAKLAVA)
            override fun buildNotification(): Notification.Builder {
                return buildBaseNotification(appContext, FOOD_ENROUTE)
                    .setContentTitle("Your order is on its way")
                    .setContentText("Enroute to destination")
                    .setStyle(buildBaseProgressStyle(FOOD_ENROUTE)
                        // Icon "tracker": phần tử chạy trên thanh tiến trình.
                        .setProgressTrackerIcon(IconCompat.createWithResource(
                            appContext, R.drawable.shopping_bag).toIcon(appContext))
                        .setProgress(50)
                    )
                    .setLargeIcon(
                        IconCompat.createWithResource(
                            appContext, R.drawable.cupcake).toIcon(appContext))
                    // setWhen: mốc thời gian dự kiến giao, hệ thống hiển thị "còn bao lâu".
                    .setWhen(System.currentTimeMillis().plus(11 * 60 * 1000 /* 10 min */))
            }
        },
        /**
         * Bước 3 (18 giây): shipper đã tới nơi và trả hàng. Tiến độ 75%.
         *
         * Trạng thái này thêm 2 nút hành động ("Got it", "Tip") trong buildBaseNotification.
         */
        FOOD_ARRIVING(18000) {
            @RequiresApi(Build.VERSION_CODES.BAKLAVA)
            override fun buildNotification(): Notification.Builder {
                return buildBaseNotification(appContext, FOOD_ARRIVING)
                    .setContentTitle("Your order is arriving and has been dropped off")
                    .setContentText("Enjoy & don't forget to refrigerate any perishable items.")
                    .setStyle(buildBaseProgressStyle(FOOD_ARRIVING)
                        // Đổi icon tracker sang xe tải vì đã chuyển sang khâu giao hàng.
                        .setProgressTrackerIcon(IconCompat.createWithResource(
                            appContext, R.drawable.delivery_truck).toIcon(appContext))
                        .setProgress(75)
                    )
                    .setLargeIcon(
                        IconCompat.createWithResource(
                            appContext, R.drawable.cupcake).toIcon(appContext))
                    .setWhen(System.currentTimeMillis().plus(11 * 60 * 500 /* 5 min */))
            }
        },
        /**
         * Bước 4 (21 giây): đơn hoàn tất. Tiến độ 100%, tracker đổi thành dấu tick xanh.
         */
        ORDER_COMPLETE(21000) {
            @RequiresApi(Build.VERSION_CODES.BAKLAVA)
            override fun buildNotification(): Notification.Builder {
                return buildBaseNotification(appContext, ORDER_COMPLETE)
                    .setContentTitle("Your order is complete.")
                    .setContentText("Thank you for using JetSnack for your snacking needs.")
                    .setStyle(buildBaseProgressStyle(ORDER_COMPLETE)
                        // Dấu tick tròn = đã hoàn thành.
                        .setProgressTrackerIcon(IconCompat.createWithResource(
                            appContext, R.drawable.check_circle).toIcon(appContext))
                        .setProgress(100)
                    )
                    .setShortCriticalText("Arrived")
                    .setLargeIcon(IconCompat.createWithResource(
                        appContext, R.drawable.cupcake).toIcon(appContext))
            }
        };

        /**
         * Kiểm tra hệ thống có đang bật chế độ tối (Dark mode) hay không.
         *
         * Đọc `uiMode` từ Configuration rồi lọc bằng bitmask
         * [Configuration.UI_MODE_NIGHT_MASK] để lấy phần thông tin "sáng/tối".
         *
         * @return `true` nếu thiết bị đang ở chế độ tối.
         */
        fun isDarkModeActive(): Boolean {
            return (appContext.resources.configuration.uiMode
                    and Configuration.UI_MODE_NIGHT_MASK)== Configuration.UI_MODE_NIGHT_YES
        }

        /**
         * Dựng phần "khung xương" dùng chung cho mọi notification.
         *
         * Phần này chứa các yếu tố BẮT BUỘC và các yếu tố giúp notification được
         * hệ thống chọn làm Live Update:
         * - `setSmallIcon`: bắt buộc, nếu thiếu notification sẽ bị vứt bỏ.
         * - `setOngoing(true)`: notification "đang diễn ra", người dùng không vuốt bỏ được.
         *   Đây là một trong các điều kiện để được promote.
         * - `setVisibility(VISIBILITY_PUBLIC)`: cho phép hiện ĐẦY ĐỦ nội dung trên
         *   màn hình khoá. Mặc định là `VISIBILITY_PRIVATE` — khi đó nếu người dùng
         *   chọn "Hide sensitive content" trong cài đặt, lock screen chỉ hiện tiêu đề
         *   mà ẩn nội dung + thanh tiến trình.
         * - extras `android.requestPromotedOngoing = true`: cờ XIN hệ thống promote.
         * - [Notification.Action]: các nút bấm nhanh, khác nhau theo từng trạng thái.
         *
         * @param appContext context cấp Application.
         * @param orderState trạng thái cần thêm nút hành động tương ứng.
         * @return builder đã cấu hình sẵn, chờ gắn nội dung + style ở lớp trên.
         */
        fun buildBaseNotification(appContext: Context, orderState: OrderState): Notification.Builder {
            val promotedExtras = Bundle()
            // Cờ quan trọng nhất của Live Update: yêu cầu hệ thống cho phép promote
            // notification ongoing này lên khu vực hiển thị nổi bật (status bar chip).
            promotedExtras.putBoolean("android.requestPromotedOngoing", true);
            // Dùng Notification.Builder (không phải NotificationCompat) vì ProgressStyle
            // chỉ có trên Notification.Builder hệ thống.
            val notificationBuilder = Notification.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setOngoing(true)
                // Hiện đầy đủ nội dung trên lock screen. Mặc định (PRIVATE) sẽ bị ẩn
                // nội dung nếu người dùng bật "Hide sensitive content" trong cài đặt.
                .addExtras(promotedExtras)

            // Chỉ 2 trạng thái cuối mới có nút hành động nhanh.
            when (orderState) {
                INITIALIZING -> {}
                FOOD_PREPARATION -> {}
                FOOD_ENROUTE -> {}
                FOOD_ARRIVING ->
                    notificationBuilder
                        .addAction(
                            Notification.Action.Builder(null, "Got it", null).build()
                        )
                        .addAction(
                            Notification.Action.Builder(null, "Tip", null).build()
                        )
                ORDER_COMPLETE ->
                    notificationBuilder
                        .addAction(
                            Notification.Action.Builder(
                                null, "Rate delivery", null).build()
                        )
            }
            return notificationBuilder
        }

        /**
         * Tạo [ProgressStyle] — mẫu notification thanh tiến trình của Android 16 (API 36).
         *
         * Đây chính là trái tim của "Live Update". `ProgressStyle` gồm 2 lớp thông tin:
         * - **Point** (điểm mốc): các chấm tròn đánh dấu mốc 25%, 50%, 75%, 100%.
         * - **Segment** (khúc): chia thanh tiến trình thành các đoạn rời nhau,
         *   ở đây là 4 khúc, mỗi khúc chiếm 25%.
         *
         * @param orderState trạng thái đơn hàng, quyết định số Point đã "đi qua".
         * @return ProgressStyle đã cấu hình xong (màu + điểm mốc + khúc).
         */
        @RequiresApi(Build.VERSION_CODES.BAKLAVA)
        fun buildBaseProgressStyle(orderState : OrderState): ProgressStyle {
            // Màu của các chấm mốc (Point) — hồng nhạt.
            val pointColor = Color(236,183, 255, 1).toArgb()
            // Màu của các khúc thanh tiến trình (Segment) — xanh cyan.
            val segmentColor = Color(134,247,250,1).toArgb()
            var progressStyle = ProgressStyle()
                // Mặc định: hiện đủ 4 điểm mốc 25 / 50 / 75 / 100.
                .setProgressPoints(
                    listOf(
                        ProgressStyle.Point(25).setColor(pointColor),
                        ProgressStyle.Point(50).setColor(pointColor),
                        ProgressStyle.Point(75).setColor(pointColor),
                        ProgressStyle.Point(100).setColor(pointColor)
                    )
                ).setProgressSegments(
                    // Chia thanh thành 4 khúc, mỗi khúc 25% — giống 4 chặng giao hàng.
                    listOf(
                        ProgressStyle.Segment(25).setColor(segmentColor),
                        ProgressStyle.Segment(25).setColor(segmentColor),
                        ProgressStyle.Segment(25).setColor(segmentColor),
                        ProgressStyle.Segment(25).setColor(segmentColor)

                    )
                )
            // Tinh chỉnh lại danh sách Point theo từng giai đoạn:
            // càng về sau càng hiện nhiều mốc hơn.
            when (orderState) {
                INITIALIZING -> {}
                FOOD_PREPARATION -> {}
                FOOD_ENROUTE -> progressStyle.setProgressPoints(
                    listOf(
                        ProgressStyle.Point(25).setColor(pointColor)
                    )
                )
                FOOD_ARRIVING -> progressStyle.setProgressPoints(
                        listOf(
                            ProgressStyle.Point(25).setColor(pointColor),
                            ProgressStyle.Point(50).setColor(pointColor)
                        )
                )
                ORDER_COMPLETE -> progressStyle.setProgressPoints(
                        listOf(
                            ProgressStyle.Point(25).setColor(pointColor),
                            ProgressStyle.Point(50).setColor(pointColor),
                            ProgressStyle.Point(75).setColor(pointColor),
                        )
                )
            }
            return progressStyle
        }

        /**
         * Hàm trừu tượng buộc mỗi trạng thái phải tự dựng notification của mình.
         *
         * Mỗi hằng trong enum override hàm này để trả về một `Notification.Builder`
         * đã cấu hình đầy đủ (tiêu đề, nội dung, icon, thanh tiến trình...).
         */
        abstract fun buildNotification(): Notification.Builder
    }

    /**
     * Bắt đầu chuỗi Live Update cho đơn hàng.
     *
     * Cách hoạt động: duyệt qua toàn bộ [OrderState], dựng sẵn notification cho
     * từng trạng thái rồi dùng `Handler.postDelayed` để đẩy lên đúng thời điểm
     * `state.delay`. Vì mọi lần đẩy đều dùng chung [NOTIFICATION_ID], hệ thống
     * sẽ cập nhật MỘT notification duy nhất thay vì tạo 5 notification rời rạc.
     *
     * Bên cạnh việc đăng notification, hàm còn ghi log 2 thông tin phục vụ debug:
     * - [NotificationManager.canPostPromotedNotifications]: ứng dụng có được phép
     *   đăng promoted notification hay không (phụ thuộc quyền + cài đặt người dùng).
     * - `Notification.hasPromotableCharacteristics`: notification vừa dựng có đủ
     *   đặc điểm để được promote hay không.
     *
     * Lưu ý: hàm được gọi từ UI nên dùng `main looper`, và bản thân API
     * `ProgressStyle` chỉ tồn tại trên Android 16 (API 36) trở lên.
     */
    fun start() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            startLiveUpdate()
        } else {
            startStandardNotification()
        }
    }

    private class StandardStep(
        val delay: Long,
        val title: String,
        val text: String,
        val progress: Int,
        @DrawableRes val trackerIcon: Int? = null,
        val hasLargeIcon: Boolean = true,
        val actions: List<String> = emptyList(),
    )

    private val standardSteps = listOf(
        StandardStep(
            0, "You order is being placed", "Confirming with bakery...", 0,
            hasLargeIcon = false
        ),
        StandardStep(7000, "Your order is being prepared", "Next step will be delivery", 25),
        StandardStep(
            13000, "Your order is on its way", "Enroute to destination", 50,
            trackerIcon = R.drawable.shopping_bag
        ),
        StandardStep(
            18000,
            "Your order is arriving and has been dropped off",
            "Enjoy & don't forget to refrigerate any perishable items.",
            75,
            trackerIcon = R.drawable.delivery_truck,
            actions = listOf("Got it", "Tip")
        ),
        StandardStep(
            21000,
            "Your order is complete.",
            "Thank you for using JetSnack for your snacking needs.",
            100,
            trackerIcon = R.drawable.check_circle,
            actions = listOf("Rate delivery")
        ),
    )

    private fun startStandardNotification() {
        val handler = Handler(Looper.getMainLooper())
        val openApp = PendingIntent.getActivity(
            appContext,
            0,
            Intent(appContext, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val largeIcon = BitmapFactory.decodeResource(appContext.resources, R.drawable.cupcake)
            ?.let { Bitmap.createScaledBitmap(it, LARGE_ICON_SIZE_PX, LARGE_ICON_SIZE_PX, true) }

        standardSteps.forEachIndexed { index, step ->
            val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setOngoing(true)
                .setContentIntent(openApp)
                .setContentTitle(step.title)
                .setContentText(step.text)
                // Collapsed view: plain progress bar. First step has no known progress yet.
                .setProgress(100, step.progress, index == 0)
                // Expanded view: segmented bar similar to the Android 16 ProgressStyle.
                .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomBigContentView(
                    buildLegacyOrderProgressView(
                        appContext, step.title, step.text, step.progress, step.trackerIcon
                    )
                )
            if (step.hasLargeIcon) builder.setLargeIcon(largeIcon)
            step.actions.forEach { builder.addAction(0, it, openApp) }

            val notif = builder.build()
            handler.postDelayed({ notificationManager.notify(NOTIFICATION_ID, notif) }, step.delay)
        }
    }

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    private fun startLiveUpdate() {
        for (state in OrderState.entries) {
            val notif = state.buildNotification().build()
            Handler(Looper.getMainLooper()).postDelayed({
                notificationManager.notify(NOTIFICATION_ID, notif)
                Logger.getLogger("canPostPromotedNotifications")
                    .log(
                        Level.INFO,
                        notificationManager.canPostPromotedNotifications().toString())
                Logger.getLogger("hasPromotableCharacteristics")
                    .log(
                        Level.INFO,
                        notif.hasPromotableCharacteristics().toString())

            }, state.delay)
        }

    }
}