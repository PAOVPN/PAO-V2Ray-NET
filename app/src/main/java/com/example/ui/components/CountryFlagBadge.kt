package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.SurfaceElevated

@Composable
fun CountryFlagBadge(
    countryCode: String,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp
) {
    val code = countryCode.uppercase()
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(SurfaceElevated)
            .border(1.2.dp, BorderSubtle, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        when (code) {
            "SG" -> Canvas(Modifier.fillMaxSize()) {
                drawRect(Color(0xFFEF3340), size = Size(this.size.width, this.size.height / 2f))
                drawRect(Color.White, topLeft = Offset(0f, this.size.height / 2f), size = Size(this.size.width, this.size.height / 2f))
                drawCircle(Color.White, radius = this.size.minDimension * 0.14f, center = Offset(this.size.width * 0.30f, this.size.height * 0.27f))
                drawCircle(Color(0xFFEF3340), radius = this.size.minDimension * 0.12f, center = Offset(this.size.width * 0.35f, this.size.height * 0.27f))
            }
            "JP" -> Canvas(Modifier.fillMaxSize()) {
                drawRect(Color.White)
                drawCircle(Color(0xFFBC002D), radius = this.size.minDimension * 0.27f)
            }
            "TH" -> Canvas(Modifier.fillMaxSize()) {
                val h = this.size.height / 6f
                drawRect(Color(0xFFA51931), topLeft = Offset(0f, 0f), size = Size(this.size.width, h))
                drawRect(Color(0xFFF4F5F8), topLeft = Offset(0f, h), size = Size(this.size.width, h))
                drawRect(Color(0xFF2D2A4A), topLeft = Offset(0f, h * 2f), size = Size(this.size.width, h * 2f))
                drawRect(Color(0xFFF4F5F8), topLeft = Offset(0f, h * 4f), size = Size(this.size.width, h))
                drawRect(Color(0xFFA51931), topLeft = Offset(0f, h * 5f), size = Size(this.size.width, h))
            }
            "MM" -> Canvas(Modifier.fillMaxSize()) {
                val h = this.size.height / 3f
                drawRect(Color(0xFFFECB00), topLeft = Offset(0f, 0f), size = Size(this.size.width, h))
                drawRect(Color(0xFF34B233), topLeft = Offset(0f, h), size = Size(this.size.width, h))
                drawRect(Color(0xFFEA2839), topLeft = Offset(0f, h * 2f), size = Size(this.size.width, h))
                drawCircle(Color.White, radius = this.size.minDimension * 0.16f)
            }
            "US" -> Canvas(Modifier.fillMaxSize()) {
                val stripeH = this.size.height / 7f
                for (i in 0 until 7) {
                    drawRect(
                        color = if (i % 2 == 0) Color(0xFFB22234) else Color.White,
                        topLeft = Offset(0f, i * stripeH),
                        size = Size(this.size.width, stripeH + 1f)
                    )
                }
                drawRect(Color(0xFF3C3B6E), size = Size(this.size.width * 0.48f, this.size.height * 0.54f))
            }
            "DE" -> Canvas(Modifier.fillMaxSize()) {
                val h = this.size.height / 3f
                drawRect(Color(0xFF101010), topLeft = Offset(0f, 0f), size = Size(this.size.width, h))
                drawRect(Color(0xFFDD0000), topLeft = Offset(0f, h), size = Size(this.size.width, h))
                drawRect(Color(0xFFFFCE00), topLeft = Offset(0f, h * 2f), size = Size(this.size.width, h))
            }
            "NL" -> Canvas(Modifier.fillMaxSize()) {
                val h = this.size.height / 3f
                drawRect(Color(0xFFAE1C28), topLeft = Offset(0f, 0f), size = Size(this.size.width, h))
                drawRect(Color.White, topLeft = Offset(0f, h), size = Size(this.size.width, h))
                drawRect(Color(0xFF21468B), topLeft = Offset(0f, h * 2f), size = Size(this.size.width, h))
            }
            "ID" -> Canvas(Modifier.fillMaxSize()) {
                drawRect(Color(0xFFCE1126), size = Size(this.size.width, this.size.height / 2f))
                drawRect(Color.White, topLeft = Offset(0f, this.size.height / 2f), size = Size(this.size.width, this.size.height / 2f))
            }
            "IN" -> Canvas(Modifier.fillMaxSize()) {
                val h = this.size.height / 3f
                drawRect(Color(0xFFFF9933), topLeft = Offset(0f, 0f), size = Size(this.size.width, h))
                drawRect(Color.White, topLeft = Offset(0f, h), size = Size(this.size.width, h))
                drawRect(Color(0xFF138808), topLeft = Offset(0f, h * 2f), size = Size(this.size.width, h))
                drawCircle(Color(0xFF000080), radius = this.size.minDimension * 0.1f)
            }
            "KR" -> Canvas(Modifier.fillMaxSize()) {
                drawRect(Color.White)
                drawArc(
                    color = Color(0xFFCD2E3A),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(this.size.width * 0.25f, this.size.height * 0.25f),
                    size = Size(this.size.width * 0.5f, this.size.height * 0.5f)
                )
                drawArc(
                    color = Color(0xFF0047A0),
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(this.size.width * 0.25f, this.size.height * 0.25f),
                    size = Size(this.size.width * 0.5f, this.size.height * 0.5f)
                )
            }
            "HK" -> Canvas(Modifier.fillMaxSize()) {
                drawRect(Color(0xFFDE2910))
                drawCircle(Color.White, radius = this.size.minDimension * 0.17f)
            }
            "GB" -> Canvas(Modifier.fillMaxSize()) {
                drawRect(Color(0xFF012169))
                drawRect(Color.White, topLeft = Offset(0f, this.size.height * 0.38f), size = Size(this.size.width, this.size.height * 0.24f))
                drawRect(Color.White, topLeft = Offset(this.size.width * 0.38f, 0f), size = Size(this.size.width * 0.24f, this.size.height))
                drawRect(Color(0xFFC8102E), topLeft = Offset(0f, this.size.height * 0.43f), size = Size(this.size.width, this.size.height * 0.14f))
                drawRect(Color(0xFFC8102E), topLeft = Offset(this.size.width * 0.43f, 0f), size = Size(this.size.width * 0.14f, this.size.height))
            }
            "VN" -> Canvas(Modifier.fillMaxSize()) {
                drawRect(Color(0xFFDA251D))
                drawCircle(Color(0xFFFFFF00), radius = this.size.minDimension * 0.17f)
            }
            "MY" -> Canvas(Modifier.fillMaxSize()) {
                val stripeH = this.size.height / 6f
                for (i in 0 until 6) {
                    drawRect(
                        color = if (i % 2 == 0) Color(0xFFCC0001) else Color.White,
                        topLeft = Offset(0f, i * stripeH),
                        size = Size(this.size.width, stripeH + 1f)
                    )
                }
                drawRect(Color(0xFF010066), size = Size(this.size.width * 0.5f, this.size.height * 0.5f))
                drawCircle(Color(0xFFFFCC00), radius = this.size.minDimension * 0.11f, center = Offset(this.size.width * 0.25f, this.size.height * 0.25f))
            }
            else -> {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = "Server region $code",
                    tint = CyanAccent,
                    modifier = Modifier.size(size * 0.62f)
                )
            }
        }
    }
}
