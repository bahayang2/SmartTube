package com.liskovsoft.bilibili

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import com.liskovsoft.smartyoutubetv2.common.misc.DiscoveryArtwork
import com.liskovsoft.smartyoutubetv2.common.misc.DiscoveryArtwork.*

@Composable
internal fun DiscoveryCover(art: DiscoveryArtwork) {
    val measurer = rememberTextMeasurer()
    Spacer(Modifier.fillMaxWidth().aspectRatio(WIDTH.toFloat() / HEIGHT).clipToBounds().drawWithCache {
        val background = Brush.linearGradient(listOf(Color(art.startColor), Color(art.endColor)))
        val label = measurer.measure(art.label, TextStyle(color = Color.White, fontWeight = FontWeight.Bold,
            fontSize = TITLE.toFloat().toSp()), softWrap = false)
        val fit = minOf(1f, LABEL_WIDTH.toFloat() / label.size.width)
        onDrawBehind {
            drawRect(background)
            scale(size.width / WIDTH, size.height / HEIGHT, pivot = Offset.Zero) {
                art.drawIcon(object : Shapes {
                    override fun circle(color: Int, x: Float, y: Float, radius: Float, outline: Boolean) {
                        drawCircle(Color(color), radius, Offset(x, y), style = if (outline) Stroke(1f) else Fill)
                    }

                    override fun roundRect(color: Int, x: Float, y: Float, width: Float, height: Float, radius: Float) {
                        drawRoundRect(Color(color), Offset(x, y), Size(width, height), CornerRadius(radius))
                    }
                })
                translate(INSET.toFloat(), (HEIGHT - label.size.height * fit) / 2f) {
                    scale(fit, pivot = Offset.Zero) { drawText(label) }
                }
            }
        }
    })
}
