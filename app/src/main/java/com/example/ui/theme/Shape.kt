package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// 16dp card corners requirement
val CardCornerRadius = 16.dp
val CardShape = RoundedCornerShape(CardCornerRadius)

val Shapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = CardShape,
    extraLarge = RoundedCornerShape(24.dp)
)
