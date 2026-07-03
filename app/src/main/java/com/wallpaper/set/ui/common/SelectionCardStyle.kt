package com.hilamalu.oshiwall.ui.common

import androidx.compose.foundation.border
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** 複数選択中のグリッドアイテムに付ける選択枠(選択されていない場合は変化なし)。 */
@Composable
fun Modifier.selectionBorder(isSelected: Boolean): Modifier =
    if (isSelected)
        border(3.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium)
    else this

/** 選択中のグリッドアイテムを少し高く見せるelevation。 */
@Composable
fun selectionCardElevation(isSelected: Boolean): CardElevation =
    CardDefaults.cardElevation(defaultElevation = if (isSelected) 4.dp else 2.dp)
