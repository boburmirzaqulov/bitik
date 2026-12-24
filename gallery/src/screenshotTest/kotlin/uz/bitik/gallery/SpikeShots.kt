package uz.bitik.gallery

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import uz.bitik.design.SpikeChip

@PreviewTest
@Preview(showBackground = true, widthDp = 360)
@Composable
fun SpikeChipShot() { SpikeChip("Saqlaş") }
