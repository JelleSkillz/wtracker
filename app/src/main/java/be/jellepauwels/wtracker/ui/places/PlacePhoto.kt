package be.jellepauwels.wtracker.ui.places

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import be.jellepauwels.wtracker.places.PlacePhotos

/** The stored photo of a place, at most [maxHeight] high, with rounded corners. */
@Composable
fun PlacePhoto(name: String, modifier: Modifier = Modifier, maxHeight: Int = 240, maxSide: Int = 1024) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, name) {
        value = PlacePhotos.load(context, name, maxSide)?.asImageBitmap()
    }
    bitmap?.let {
        Image(
            bitmap = it,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .heightIn(max = maxHeight.dp)
                .clip(RoundedCornerShape(8.dp)),
        )
    }
}
