/*
 * Copyright 2021 The Android Open Source Project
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

package com.example.jetsnack.model

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import com.example.jetsnack.R
import com.example.jetsnack.ui.home.notification.SnackbarNotificationManager
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Một thông báo (message) cần hiển thị dưới dạng snackbar trên màn hình.
 *
 * @param id định danh duy nhất của message, dùng để biết message nào đã hiển thị
 *   xong và cần xoá khỏi hàng đợi. Sinh ra bằng `UUID.randomUUID()`
 *   (lấy 64 bit cao nhất).
 * @param messageId resource id của chuỗi hiển thị (ví dụ
 *   `R.string.cart_increase_error`). Cố ý lưu **resource id** thay vì chuỗi đã
 *   dịch, để khi đổi ngôn ngữ / cấu hình thì message vẫn lấy được bản dịch đúng
 *   tại thời điểm hiển thị.
 */
data class Message(val id: Long, @StringRes val messageId: Int)

/**
 * Hàng đợi snackbar toàn cục của ứng dụng (singleton).
 *
 * Vì sao dùng `object`: bất kỳ chỗ nào trong app (ViewModel, Composable...)
 * cũng có thể gọi [showMessage] mà không cần truyền instance qua nhiều tầng.
 *
 * Cơ chế hoạt động:
 * 1. Nơi gọi bỏ message vào hàng đợi qua [showMessage].
 * 2. `JetsnackScaffoldState` (trong `ui/components/Scaffold.kt`) `collect`
 *    [messages] rồi gọi `SnackbarHostState.showSnackbar(...)` để hiện lên.
 * 3. Sau khi hiện xong, Scaffold gọi [setMessageShown] để xoá message khỏi hàng đợi.
 *
 * Nhờ vậy UI không cần biết message đến từ đâu, và message không bị mất khi
 * màn hình đang recompose / đổi cấu hình.
 */
object SnackbarManager {

    /**
     * Hàng đợi message nội bộ (mutable).
     *
     * Chỉ dùng trong class này; bên ngoài chỉ được đọc qua [messages].
     */
    private val _messages: MutableStateFlow<List<Message>> = MutableStateFlow(emptyList())

    /**
     * Bản chỉ-đọc của hàng đợi message, để UI quan sát.
     *
     * `asStateFlow()` bọc lại `MutableStateFlow` thành `StateFlow` chỉ-đọc,
     * ngăn bên ngoài sửa trực tiếp.
     */
    val messages: StateFlow<List<Message>> get() = _messages.asStateFlow()

    /**
     * Đưa một message mới vào hàng đợi để hiển thị.
     *
     * Message được **thêm vào cuối** danh sách, không ghi đè message đang hiện.
     * Nếu đang có snackbar hiển thị thì message mới sẽ chờ tới lượt.
     *
     * @param messageTextId resource id của chuỗi cần hiển thị
     *   (ví dụ `R.string.cart_increase_error`).
     */
    fun showMessage(@StringRes messageTextId: Int) {
        // `update` là thao tác nguyên tử (atomic): đọc giá trị hiện tại rồi
        // ghi giá trị mới, an toàn khi nhiều coroutine cùng gọi một lúc.
        _messages.update { currentMessages ->
            currentMessages + Message(
                // Sinh id duy nhất: UUID 128 bit, chỉ lấy 64 bit cao nhất là đủ.
                id = UUID.randomUUID().mostSignificantBits,
                messageId = messageTextId
            )
        }
    }

    /**
     * Đánh dấu một message đã hiển thị xong và xoá nó khỏi hàng đợi.
     *
     * Được `JetsnackScaffoldState` gọi ngay **trước khi** hiện snackbar, để
     * lần collect tiếp theo không hiển thị lại message này lần nữa
     * (tránh vòng lặp vô hạn).
     *
     * @param messageId id của message cần xoá (chính là [Message.id]).
     */
    fun setMessageShown(messageId: Long) {
        // Giữ lại mọi message có id KHÁC id cần xoá.
        _messages.update { currentMessages ->
            currentMessages.filterNot { it.id == messageId }
        }
    }

    /**
     * Đặt hàng — **điểm nối giữa UI và chuỗi Android Live Update**.
     *
     * Hàm làm 2 việc:
     * 1. Hiện snackbar "Order placed using saved payment" cho người dùng.
     * 2. Gọi `SnackbarNotificationManager.start()` để bắt đầu chuỗi notification
     *    theo dõi tiến trình đơn hàng (đặt món -> chuẩn bị -> giao -> hoàn tất).
     *
     * Luồng đầy đủ:
     * ```
     * CartViewModel.checkoutSnacks()
     *      -> SnackbarManager.checkoutSnacks()        ← hàm này
     *           ├─ showMessage(order_placed)          ← snackbar trong app
     *           └─ SnackbarNotificationManager.start() ← Live Update notification
     * ```
     *
     * ⚠️ `@RequiresApi(BAKLAVA)` = **Android 16 (API 36) trở lên**.
     * Trên Android 15 trở xuống, `Notification.ProgressStyle` không tồn tại nên
     * không thể đăng loại notification này. Muốn hỗ trợ máy cũ phải dùng nhánh
     * `feature/legacy-segmented-notification` (dựng lại thanh tiến trình bằng
     * `RemoteViews`).
     */
    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    fun checkoutSnacks() {
        // Bước 1: hiện snackbar xác nhận đã đặt hàng trong app.
        showMessage(R.string.order_placed)
        // Bước 2: kích hoạt chuỗi notification Live Update theo dõi đơn hàng.
        SnackbarNotificationManager.start()
    }
}
