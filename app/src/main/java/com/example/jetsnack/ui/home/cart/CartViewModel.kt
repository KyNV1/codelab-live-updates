/*
 * Copyright 2020 The Android Open Source Project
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

package com.example.jetsnack.ui.home.cart

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.jetsnack.R
import com.example.jetsnack.model.OrderLine
import com.example.jetsnack.model.SnackRepo
import com.example.jetsnack.model.SnackbarManager
import com.example.jetsnack.model.snacks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * ViewModel giữ nội dung giỏ hàng và xử lý mọi thao tác thay đổi giỏ.
 *
 * Vai trò trong kiến trúc MVVM:
 * - Giữ "nguồn sự thật duy nhất" (single source of truth) cho giỏ hàng dưới dạng
 *   [StateFlow], UI chỉ việc `collectAsStateWithLifecycle()` để quan sát.
 * - Tiếp nhận thao tác người dùng (thêm/bớt/xoá món) và cập nhật state.
 * - Điều phối việc đặt hàng: [checkoutSnacks] là điểm khởi động chuỗi
 *   **Android Live Update** (notification theo dõi tiến trình đơn hàng).
 *
 * Lưu ý: class này KHÔNG tự dựng notification. Nó chỉ gọi
 * `SnackbarManager.checkoutSnacks()`, rồi `SnackbarManager` mới gọi tiếp
 * `SnackbarNotificationManager.start()` để đẩy notification lên hệ thống.
 *
 * @param snackbarManager bộ quản lý snackbar trong app (hiển thị thông báo ngắn).
 * @param snackRepository nguồn dữ liệu món ăn; hiện là repo giả (fake repo)
 *   trả về dữ liệu tĩnh từ [SnackRepo].
 *
 * TODO: Move data to Repository so it can be displayed and changed consistently throughout the app.
 */
class CartViewModel(
    private val snackbarManager: SnackbarManager,
    snackRepository: SnackRepo
) : ViewModel() {

    /**
     * State nội bộ (mutable) của giỏ hàng.
     *
     * Dùng `MutableStateFlow` để khi giá trị thay đổi, mọi Composable đang
     * quan sát sẽ tự động recompose. Chỉ class này được phép sửa (private).
     */
    private val _orderLines: MutableStateFlow<List<OrderLine>> =
        MutableStateFlow(snackRepository.getCart())

    /**
     * Bản chỉ-đọc (read-only) của giỏ hàng, expose ra cho UI.
     *
     * Khai báo kiểu [StateFlow] (không phải MutableStateFlow) để bên ngoài
     * không thể `.value = ...` trực tiếp, buộc mọi thay đổi phải đi qua
     * các hàm nghiệp vụ bên dưới.
     */
    val orderLines: StateFlow<List<OrderLine>> get() = _orderLines

    /**
     * Bộ đếm số lần gọi API, dùng cho logic giả lập lỗi ngẫu nhiên.
     *
     * Chỉ phục vụ mục đích demo của sample app.
     */
    private var requestCount = 0

    /**
     * Giả lập lỗi mạng: cứ mỗi 5 lần gọi thì lần thứ 5 sẽ "thất bại".
     *
     * Cách hoạt động: tăng [requestCount] lên 1 rồi lấy dư cho 5.
     * Khi số dư bằng 0 (tức bội số của 5) thì trả về `true` = lần này lỗi.
     *
     * @return `true` nếu lần gọi này được coi là thất bại.
     */
    private fun shouldRandomlyFail(): Boolean = ++requestCount % 5 == 0

    /**
     * Thêm một món vào giỏ với số lượng ban đầu là 1.
     *
     * Không kiểm tra trùng lặp: nếu món đã có trong giỏ thì vẫn tạo thêm một
     * dòng [OrderLine] mới (hành vi của sample app, không phải bug).
     *
     * @param snackId chỉ số (index) của món trong danh sách [snacks], KHÔNG phải
     *   `Snack.id`.
     */
    fun addSnack(snackId: Int) {
        // Tạo list mới thay vì sửa list cũ: giữ nguyên tính bất biến (immutable),
        // nhờ đó StateFlow nhận ra thay đổi và phát lại cho UI.
        _orderLines.value = _orderLines.value.toMutableList().apply {
            add(OrderLine(snacks[snackId], 1))
        }
    }

    /**
     * Tăng số lượng của một món trong giỏ lên 1.
     *
     * Nếu rơi vào lần "lỗi ngẫu nhiên" ([shouldRandomlyFail]) thì không cập nhật
     * giỏ mà hiện snackbar báo lỗi cho người dùng.
     *
     * @param snackId `Snack.id` của món cần tăng.
     */
    fun increaseSnackCount(snackId: Long) {
        if (!shouldRandomlyFail()) {
            // Tìm dòng hiện tại để biết số lượng đang có.
            val currentCount = _orderLines.value.first { it.snack.id == snackId }.count
            updateSnackCount(snackId, currentCount + 1)
        } else {
            snackbarManager.showMessage(R.string.cart_increase_error)
        }
    }

    /**
     * Giảm số lượng của một món trong giỏ đi 1.
     *
     * Có 2 nhánh xử lý:
     * - Nếu số lượng đang là 1: giảm nữa sẽ thành 0 -> xoá hẳn món khỏi giỏ.
     * - Ngược lại: chỉ cập nhật số lượng mới.
     *
     * Nếu rơi vào lần "lỗi ngẫu nhiên" ([shouldRandomlyFail]) thì giữ nguyên giỏ
     * và hiện snackbar báo lỗi.
     *
     * @param snackId `Snack.id` của món cần giảm.
     */
    fun decreaseSnackCount(snackId: Long) {
        if (!shouldRandomlyFail()) {
            val currentCount = _orderLines.value.first { it.snack.id == snackId }.count
            if (currentCount == 1) {
                // Số lượng chỉ còn 1 -> xoá món khỏi giỏ thay vì để 0.
                removeSnack(snackId)
            } else {
                // Còn nhiều hơn 1 -> giảm đi 1 đơn vị.
                updateSnackCount(snackId, currentCount - 1)
            }
        } else {
            snackbarManager.showMessage(R.string.cart_decrease_error)
        }
    }

    /**
     * Đặt hàng — **điểm khởi động chuỗi Android Live Update**.
     *
     * Đây là cầu nối giữa UI (nút Checkout) và hệ thống notification:
     *
     * ```
     * Nút Checkout (Cart.kt)
     *      -> CartViewModel.checkoutSnacks()      ← hàm này
     *      -> SnackbarManager.checkoutSnacks()
     *      -> SnackbarNotificationManager.start()
     *      -> NotificationManager.notify(...)     ← notification hiện ra
     * ```
     *
     * Việc dựng notification KHÔNG nằm ở đây mà do
     * `SnackbarNotificationManager` đảm nhận. ViewModel chỉ ra lệnh "đặt hàng".
     *
     * Lưu ý về code hiện tại: đoạn dựng chuỗi `orderString` bên dưới là phần
     * còn sót lại (dead code) — nó liệt kê tên các món trong đơn nhưng kết quả
     * KHÔNG được dùng ở đâu cả. Có thể xoá an toàn nếu muốn gọn.
     */
    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    fun checkoutSnacks() {
        // Ghi chú gốc: kick-off checkout và Live Update trạng thái đơn hàng.

        // --- Đoạn dead code: dựng chuỗi tên món nhưng không dùng ---
        val orderString = StringBuilder( "Placed order for: ")
        val orderLines = SnackRepo.getCart()
        for (i in orderLines.indices) {
            val item = orderLines[i]
            val isLast = i == orderLines.size - 1
            orderString.append(item.snack.name)
            if (!isLast) {
                orderString.append(",")
            }
        }
        // --- Hết dead code ---

        // Việc thực sự có tác dụng: hiện snackbar + kích hoạt notification
        // theo dõi tiến trình đơn hàng (Android Live Update).
        snackbarManager.checkoutSnacks()
    }

    /**
     * Xoá sạch giỏ hàng.
     *
     * Chỉ dùng nội bộ, ví dụ trong [reorderRecentOrder] trước khi nạp lại đơn cũ.
     */
    private fun clearCart() {
        _orderLines.value = emptyList()
    }

    /**
     * Xoá một món khỏi giỏ.
     *
     * @param snackId `Snack.id` của món cần xoá.
     */
    fun removeSnack(snackId: Long) {
        // filterNot: giữ lại mọi dòng có id KHÁC id cần xoá.
        _orderLines.value = _orderLines.value.filter { it.snack.id != snackId }
    }

    /**
     * Nạp lại giỏ hàng từ một đơn cũ (chức năng "đặt lại" trên widget).
     *
     * Widget `RecentOrdersWidget` truyền danh sách chỉ số món qua Intent;
     * `Cart.kt` tách chuỗi đó thành `List<Int>` rồi gọi hàm này.
     *
     * @param cartItems danh sách **index** của món trong [snacks]
     *   (không phải `Snack.id`).
     */
    fun reorderRecentOrder(cartItems : List<Int>){
        // Xoá giỏ hiện tại trước để tránh cộng dồn với đơn cũ.
        clearCart()
        cartItems.forEach { addSnack(it) }
    }

    /**
     * Cập nhật số lượng của một món trong giỏ.
     *
     * Dùng `map` để tạo list mới: dòng nào trùng id thì `copy(count = ...)`,
     * các dòng khác giữ nguyên. Cách này đảm bảo StateFlow phát hiện thay đổi.
     *
     * @param snackId `Snack.id` của món cần cập nhật.
     * @param count số lượng mới.
     */
    private fun updateSnackCount(snackId: Long, count: Int) {
        _orderLines.value = _orderLines.value.map {
            if (it.snack.id == snackId) {
                it.copy(count = count)
            } else {
                it
            }
        }
    }

    /**
     * Factory tạo [CartViewModel] có tham số khởi tạo.
     *
     * Vì sao cần: `CartViewModel` nhận dependency qua constructor
     * ([SnackbarManager], [SnackRepo]), trong khi `viewModel()` mặc định
     * của AndroidX chỉ tạo được class có constructor rỗng. Factory này
     * "dạy" cho ViewModelProvider cách khởi tạo đúng.
     *
     * Cách dùng trong Composable:
     * ```
     * val vm: CartViewModel = viewModel(factory = CartViewModel.provideFactory())
     * ```
     *
     * @param snackbarManager mặc định dùng singleton [SnackbarManager].
     * @param snackRepository mặc định dùng [SnackRepo] (repo giả).
     * @return một [ViewModelProvider.Factory] tạo ra [CartViewModel].
     */
    companion object {
        fun provideFactory(
            snackbarManager: SnackbarManager = SnackbarManager,
            snackRepository: SnackRepo = SnackRepo
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            // ViewModelProvider.Factory trả về kiểu generic T, nên phải ép kiểu
            // thủ công -> tắt cảnh báo UNCHECKED_CAST.
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CartViewModel(snackbarManager, snackRepository) as T
            }
        }
    }
}
