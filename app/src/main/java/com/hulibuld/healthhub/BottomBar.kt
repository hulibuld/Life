package com.hulibuld.healthhub

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class NavItem(val key: String, val label: String, val icon: ImageVector)

/** iOS 风格悬浮药丸底栏：蓝色滑块随选中项弹动、图标缩放、颜色过渡。 */
@Composable
fun LifeBottomBar(items: List<NavItem>, selected: String, onSelect: (String) -> Unit) {
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 18.dp,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(6.dp)) {
            val count = items.size.coerceAtLeast(1)
            val itemW = maxWidth / count
            val idx = items.indexOfFirst { it.key == selected }.coerceAtLeast(0)
            val offset by animateDpAsState(
                targetValue = itemW * idx,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                label = "pill"
            )
            // 蓝色药丸滑块
            Box(
                Modifier.offset(x = offset).width(itemW).height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF1C1C1E), Color(0xFF6B6B70))))
            )
            Row(Modifier.fillMaxWidth()) {
                items.forEach { it2 ->
                    val sel = it2.key == selected
                    val scale by animateFloatAsState(if (sel) 1.1f else 1f, spring(), label = "sc")
                    val tint = if (sel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                    Column(
                        Modifier.width(itemW).height(52.dp)
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(it2.key) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(it2.icon, null, Modifier.size(22.dp).graphicsLayer { scaleX = scale; scaleY = scale }, tint = tint)
                        Spacer(Modifier.height(2.dp))
                        Text(it2.label, fontSize = 10.sp, color = tint, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}
