package app.aaps.ui.compose.carbsDialog

import androidx.compose.runtime.Composable

/** Desktop: no camera, so no photo buttons. Typed AI lookups still work. */
@Composable
internal actual fun rememberMealPhotoPicker(
    onPhoto: (ByteArray) -> Unit,
    onError: (String) -> Unit
): MealPhotoPicker? = null
