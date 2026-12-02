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

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import com.example.jetsnack.R

private const val SEGMENT_SIZE = 25

private val segmentIds = intArrayOf(
    R.id.order_segment_1, R.id.order_segment_2, R.id.order_segment_3, R.id.order_segment_4
)
private val pointIds = intArrayOf(
    R.id.order_point_1, R.id.order_point_2, R.id.order_point_3, R.id.order_point_4
)
private val trackerIds = intArrayOf(
    R.id.order_tracker_1, R.id.order_tracker_2, R.id.order_tracker_3, R.id.order_tracker_4
)

/**
 * Builds the expanded notification body for Android 15 and below: a four-segment progress bar
 * that mimics the Android 16 ProgressStyle.
 *
 * @param progress order progress in [0, 100], in steps of 25. Segments up to it are filled.
 * @param trackerIcon icon drawn in place of the point at [progress]; null keeps the plain point.
 */
internal fun buildLegacyOrderProgressView(
    context: Context,
    title: String,
    text: String,
    progress: Int,
    @DrawableRes trackerIcon: Int?,
): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.notification_order_progress)
    views.setTextViewText(R.id.order_title, title)
    views.setTextViewText(R.id.order_text, text)

    for (i in segmentIds.indices) {
        val filled = progress >= (i + 1) * SEGMENT_SIZE
        views.setImageViewResource(
            segmentIds[i],
            if (filled) R.drawable.notif_segment_done else R.drawable.notif_segment_todo
        )

        // The tracker sits on the point that matches the current progress.
        val showTracker = trackerIcon != null && progress == (i + 1) * SEGMENT_SIZE
        views.setViewVisibility(pointIds[i], if (showTracker) View.GONE else View.VISIBLE)
        views.setViewVisibility(trackerIds[i], if (showTracker) View.VISIBLE else View.GONE)
        if (showTracker) {
            views.setImageViewResource(trackerIds[i], trackerIcon!!)
        }
    }
    return views
}
