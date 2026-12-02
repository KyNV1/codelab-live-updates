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

object SnackbarNotificationManager {
    private lateinit var notificationManager: NotificationManager
    private lateinit var appContext: Context
    const val CHANNEL_ID = "live_updates_channel_id"
    private const val CHANNEL_NAME = "live_updates_channel_name"
    private const val NOTIFICATION_ID = 1234
    private const val LARGE_ICON_SIZE_PX = 256


    fun initialize(context: Context, notifManager: NotificationManager) {
        notificationManager = notifManager
        val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, IMPORTANCE_DEFAULT)
        appContext = context
        notificationManager.createNotificationChannel(channel)
    }

    private enum class OrderState(val delay: Long) {
        INITIALIZING(0) {
            @RequiresApi(Build.VERSION_CODES.BAKLAVA)
            override fun buildNotification(): Notification.Builder {
                return buildBaseNotification(appContext, INITIALIZING)
                    .setContentTitle("You order is being placed")
                    .setContentText("Confirming with bakery...")
                    .setShortCriticalText("Placing")
                    .setStyle(buildBaseProgressStyle(INITIALIZING).setProgressIndeterminate(true))
            }
        },
        FOOD_PREPARATION(7000) {
            @RequiresApi(Build.VERSION_CODES.BAKLAVA)
            override fun buildNotification(): Notification.Builder {
                return buildBaseNotification(appContext, FOOD_PREPARATION)
                    .setContentTitle("Your order is being prepared")
                    .setContentText("Next step will be delivery")
                    .setShortCriticalText("Prepping")
                    .setLargeIcon(
                        IconCompat.createWithResource(
                            appContext, R.drawable.cupcake).toIcon(appContext))
                    .setStyle(buildBaseProgressStyle(FOOD_PREPARATION).setProgress(25))
            }
        },
        FOOD_ENROUTE(13000) {
            @RequiresApi(Build.VERSION_CODES.BAKLAVA)
            override fun buildNotification(): Notification.Builder {
                return buildBaseNotification(appContext, FOOD_ENROUTE)
                    .setContentTitle("Your order is on its way")
                    .setContentText("Enroute to destination")
                    .setStyle(buildBaseProgressStyle(FOOD_ENROUTE)
                        .setProgressTrackerIcon(IconCompat.createWithResource(
                            appContext, R.drawable.shopping_bag).toIcon(appContext))
                        .setProgress(50)
                    )
                    .setLargeIcon(
                        IconCompat.createWithResource(
                            appContext, R.drawable.cupcake).toIcon(appContext))
                    .setWhen(System.currentTimeMillis().plus(11 * 60 * 1000 /* 10 min */))
            }
        },
        FOOD_ARRIVING(18000) {
            @RequiresApi(Build.VERSION_CODES.BAKLAVA)
            override fun buildNotification(): Notification.Builder {
                return buildBaseNotification(appContext, FOOD_ARRIVING)
                    .setContentTitle("Your order is arriving and has been dropped off")
                    .setContentText("Enjoy & don't forget to refrigerate any perishable items.")
                    .setStyle(buildBaseProgressStyle(FOOD_ARRIVING)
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
        ORDER_COMPLETE(21000) {
            @RequiresApi(Build.VERSION_CODES.BAKLAVA)
            override fun buildNotification(): Notification.Builder {
                return buildBaseNotification(appContext, ORDER_COMPLETE)
                    .setContentTitle("Your order is complete.")
                    .setContentText("Thank you for using JetSnack for your snacking needs.")
                    .setStyle(buildBaseProgressStyle(ORDER_COMPLETE)
                        .setProgressTrackerIcon(IconCompat.createWithResource(
                            appContext, R.drawable.check_circle).toIcon(appContext))
                        .setProgress(100)
                    )
                    .setShortCriticalText("Arrived")
                    .setLargeIcon(IconCompat.createWithResource(
                        appContext, R.drawable.cupcake).toIcon(appContext))
            }
        };

        fun isDarkModeActive(): Boolean {
            return (appContext.resources.configuration.uiMode
                    and Configuration.UI_MODE_NIGHT_MASK)== Configuration.UI_MODE_NIGHT_YES
        }

        fun buildBaseNotification(appContext: Context, orderState: OrderState): Notification.Builder {
            val promotedExtras = Bundle()
            promotedExtras.putBoolean("android.requestPromotedOngoing", true);
            val notificationBuilder = Notification.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setOngoing(true)
                .addExtras(promotedExtras)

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

        @RequiresApi(Build.VERSION_CODES.BAKLAVA)
        fun buildBaseProgressStyle(orderState : OrderState): ProgressStyle {
            val pointColor = Color(236,183, 255, 1).toArgb()
            val segmentColor = Color(134,247,250,1).toArgb()
            var progressStyle = ProgressStyle()
                .setProgressPoints(
                    listOf(
                        ProgressStyle.Point(25).setColor(pointColor),
                        ProgressStyle.Point(50).setColor(pointColor),
                        ProgressStyle.Point(75).setColor(pointColor),
                        ProgressStyle.Point(100).setColor(pointColor)
                    )
                ).setProgressSegments(
                    listOf(
                        ProgressStyle.Segment(25).setColor(segmentColor),
                        ProgressStyle.Segment(25).setColor(segmentColor),
                        ProgressStyle.Segment(25).setColor(segmentColor),
                        ProgressStyle.Segment(25).setColor(segmentColor)

                    )
                )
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

        abstract fun buildNotification(): Notification.Builder
    }

    /**
     * Live Update (ProgressStyle) only exists on Android 16+. Older versions get a standard
     * ongoing notification with a progress bar.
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