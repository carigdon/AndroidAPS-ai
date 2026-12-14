package app.aaps.ui.compose.carbsDialog

import androidx.compose.runtime.Composable

/**
 * Meal estimator (personal build): camera and gallery for the optional AI photo lookup.
 * [takePhoto] and [pickPhoto] hand a small JPEG (longest side about 1024 px) to the callback given to
 * [rememberMealPhotoPicker]. Platforms without a picker return null and the panel shows no photo buttons.
 */
internal class MealPhotoPicker(
    val takePhoto: () -> Unit,
    val pickPhoto: () -> Unit
)

@Composable
internal expect fun rememberMealPhotoPicker(
    onPhoto: (ByteArray) -> Unit,
    onError: (String) -> Unit
): MealPhotoPicker?
