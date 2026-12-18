package com.paregi.animetv

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.awt.image.BufferedImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed interface DesktopQrRenderState {
    data object Loading : DesktopQrRenderState
    data class Ready(val bitmap: ImageBitmap) : DesktopQrRenderState
    data object Failed : DesktopQrRenderState
}

@Composable
actual fun PlatformQrCode(value: String) {
    val qrState by produceState<DesktopQrRenderState>(initialValue = DesktopQrRenderState.Loading, key1 = value) {
        val encoded = withContext(Dispatchers.Default) {
            runCatching {
                val matrix = QRCodeWriter().encode(
                    value,
                    BarcodeFormat.QR_CODE,
                    360,
                    360,
                    mapOf(EncodeHintType.MARGIN to 1)
                )
                val image = BufferedImage(matrix.width, matrix.height, BufferedImage.TYPE_INT_RGB)
                for (y in 0 until matrix.height) {
                    for (x in 0 until matrix.width) {
                        image.setRGB(x, y, if (matrix[x, y]) 0x000000 else 0xFFFFFF)
                    }
                }
                image.toComposeImageBitmap()
            }.getOrNull()
        }
        this.value = if (encoded != null) DesktopQrRenderState.Ready(encoded) else DesktopQrRenderState.Failed
    }
    when (val state = qrState) {
        DesktopQrRenderState.Loading -> Box(modifier = Modifier.size(240.dp))
        DesktopQrRenderState.Failed -> Text("Could not create login QR code", color = Color.White)
        is DesktopQrRenderState.Ready -> Image(
            bitmap = state.bitmap,
            contentDescription = "Login QR code",
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(240.dp)
        )
    }
}
