package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val YuzinShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

object YuzinComponentShapes {
    val Pill = RoundedCornerShape(999.dp)
    val Chip = RoundedCornerShape(10.dp)
    val Card = RoundedCornerShape(14.dp)
    val ActionCard = RoundedCornerShape(16.dp)
    val Dialog = RoundedCornerShape(20.dp)
    val BottomSheet = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    val Composer = RoundedCornerShape(28.dp)
    val UserBubble = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)
    val AssistantCard = RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 18.dp)
    val CodeBlock = RoundedCornerShape(12.dp)
}
