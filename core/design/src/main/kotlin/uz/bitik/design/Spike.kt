package uz.bitik.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun SpikeChip(text: String) {
    Box(Modifier.background(Color(0xFF1F6F5B)).padding(horizontal = 16.dp, vertical = 10.dp)) { BasicText(text) }
}
