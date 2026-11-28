package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.EmeraldSuccess

@Composable
fun AvatarBadge(
    title: String,
    avatarColorHex: Long,
    isGroup: Boolean = false,
    isChannel: Boolean = false,
    isOnline: Boolean = false,
    size: Dp = 52.dp,
    modifier: Modifier = Modifier
) {
    val baseColor = Color(avatarColorHex)
    val gradient = Brush.linearGradient(
        colors = listOf(
            baseColor,
            baseColor.copy(alpha = 0.75f)
        )
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(gradient),
            contentAlignment = Alignment.Center
        ) {
            when {
                isChannel -> {
                    Icon(
                        imageVector = Icons.Default.Campaign,
                        contentDescription = "Channel icon",
                        tint = Color.White,
                        modifier = Modifier.size(size * 0.52f)
                    )
                }
                isGroup -> {
                    Icon(
                        imageVector = Icons.Default.Group,
                        contentDescription = "Group icon",
                        tint = Color.White,
                        modifier = Modifier.size(size * 0.52f)
                    )
                }
                else -> {
                    val initials = getInitials(title)
                    Text(
                        text = initials,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = (size.value * 0.38f).sp
                    )
                }
            }
        }

        // Online indicator badge
        if (isOnline && !isChannel) {
            val badgeSize = (size * 0.28f).coerceAtLeast(10.dp)
            val borderSize = 2.dp
            Box(
                modifier = Modifier
                    .size(badgeSize)
                    .align(Alignment.BottomEnd)
                    .offset(x = (-1).dp, y = (-1).dp)
                    .clip(CircleShape)
                    .background(EmeraldSuccess)
                    .border(borderSize, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
    }
}

private fun getInitials(name: String): String {
    val clean = name.trim().replace(Regex("[^a-zA-Z0-9 ]"), "")
    val parts = clean.split(" ").filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> "P"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> "${parts[0].take(1)}${parts[1].take(1)}".uppercase()
    }
}
