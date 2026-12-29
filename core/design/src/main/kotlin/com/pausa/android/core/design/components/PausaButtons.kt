package com.pausa.android.core.design.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing

@Composable
fun PausaPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier =
            modifier
                .heightIn(min = PausaSpacing.PrimaryButtonMinHeight)
                .widthIn(min = PausaSpacing.MinTouchTarget),
        shape = RoundedCornerShape(PausaSpacing.ButtonRadius),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = PausaColors.MintAccent,
                contentColor = PausaColors.OnMint,
                disabledContainerColor = PausaColors.DisabledContainer,
                disabledContentColor = PausaColors.DisabledContent,
            ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(PausaSpacing.Sm))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            softWrap = true,
            maxLines = 4,
            overflow = TextOverflow.Clip,
        )
    }
}

@Composable
fun PausaSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isDestructive: Boolean = false,
    icon: ImageVector? = null,
) {
    val contentColor = if (isDestructive) PausaColors.CoralError else PausaColors.TextPrimary
    val borderColor = if (isDestructive) PausaColors.CoralError.copy(alpha = 0.45f) else PausaColors.BorderSubtle

    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier =
            modifier
                .heightIn(min = PausaSpacing.MinTouchTarget)
                .widthIn(min = PausaSpacing.MinTouchTarget),
        shape = RoundedCornerShape(PausaSpacing.ButtonRadius),
        border =
            BorderStroke(
                width = PausaSpacing.BorderWidth,
                color = if (enabled) borderColor else PausaColors.BorderSubtle.copy(alpha = 0.5f),
            ),
        colors =
            ButtonDefaults.outlinedButtonColors(
                containerColor = PausaColors.Surface,
                contentColor = contentColor,
                disabledContainerColor = PausaColors.Surface.copy(alpha = 0.6f),
                disabledContentColor = PausaColors.DisabledContent,
            ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(PausaSpacing.Sm))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            softWrap = true,
            maxLines = 4,
            overflow = TextOverflow.Clip,
        )
    }
}
