package app.aaps.ui.compose.carbsDialog

import androidx.compose.runtime.Composable

/** iOS: not wired yet, so no photo buttons. Typed AI lookups still work. */
@Composable
internal actual fun rememberMealPhotoPicker(
    onPhoto: (ByteArray) -> Unit,
    onError: (String) -> Unit
): MealPhotoPicker? = null
