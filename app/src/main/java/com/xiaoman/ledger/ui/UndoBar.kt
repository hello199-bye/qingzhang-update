package com.xiaoman.ledger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 删除后的「撤销」浮条：删除成功时从底部滑入，几秒后自动消失，点「撤销」把数据原样放回。
 * 只负责展示与回调，计时由调用方控制。
 */
@Composable
fun UndoBar(
    visible: Boolean,
    message: String,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Qz.colors
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200, easing = QzEasing.ExpoOut)) +
            slideInVertically(tween(260, easing = QzEasing.ExpoOut)) { it / 3 },
        exit = fadeOut(tween(160)) + slideOutVertically(tween(200, easing = QzEasing.ExpoOut)) { it / 3 },
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(50))
                .background(c.ink)
                .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                message,
                color = c.bg,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "撤销",
                color = c.lime,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .hapticClick(onClick = onUndo)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            )
            CircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "关闭提示",
                onClick = onDismiss,
                size = 32.dp,
                iconSize = 14.dp,
                bg = Color.Transparent,
                tint = c.bg.copy(alpha = 0.6f),
            )
        }
    }
}
