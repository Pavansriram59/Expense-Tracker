package com.financetracker.presentation.accounts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financetracker.R
import com.financetracker.presentation.components.FinanceLoadingState
import com.financetracker.presentation.components.FinanceMessage
import com.financetracker.presentation.theme.FinanceSpacing
import com.financetracker.presentation.theme.FinanceTheme

/** Calm full-screen loading gate while restoring the encrypted local session. */
@Composable
internal fun RestoringSessionScreen() {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(FinanceSpacing.medium),
            ) {
                BrandEmblem(modifier = Modifier.size(56.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 2.5.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(R.string.auth_restoring),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Dedicated full-screen Log In / Sign Up screen with no bottom navigation bar. */
@Composable
internal fun AuthScreen(
    state: AccountsUiState,
    onModeChange: () -> Unit,
    onSignIn: (String, String) -> Unit,
    onRegister: (String, String, String) -> Unit,
) {
    var createMode by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    // Security: never persist passwords in saved instance state.
    var password by remember { mutableStateOf("") }
    var revealPassword by remember { mutableStateOf(false) }

    LaunchedEffect(state.registered) {
        if (state.registered) createMode = false
    }

    val registering = createMode && !state.registered
    val valid = email.isNotBlank() && password.isNotEmpty() &&
        (!registering || (name.trim().length in 1..150 && password.codePointCount(0, password.length) in 8..128))

    val selectMode: (Boolean) -> Unit = { targetRegister ->
        if (targetRegister != registering && !state.busy) {
            createMode = targetRegister
            password = ""
            revealPassword = false
            onModeChange()
        }
    }

    val submit: () -> Unit = {
        if (!state.busy && valid) {
            if (registering) onRegister(name, email, password) else onSignIn(email, password)
            password = ""
            revealPassword = false
        }
    }

    val fieldShape = RoundedCornerShape(12.dp)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surface,
        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        disabledBorderColor = MaterialTheme.colorScheme.outlineVariant,
    )

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Box(Modifier.fillMaxSize()) {
            AuthGridBackdrop(
                Modifier.fillMaxWidth().height(220.dp).align(Alignment.TopEnd),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    Modifier
                        .widthIn(max = 460.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = FinanceSpacing.large, vertical = FinanceSpacing.large),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(24.dp))
                    BrandEmblem(modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(20.dp))
                    Text(
                        stringResource(R.string.auth_headline),
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.6).sp,
                        ),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.auth_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 280.dp),
                    )
                    Spacer(Modifier.height(28.dp))

                    AuthSegmentedControl(
                        registering = registering,
                        enabled = !state.busy,
                        onSelect = selectMode,
                    )

                    Spacer(Modifier.height(24.dp))

                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(FinanceSpacing.medium),
                    ) {
                        state.error?.let { FinanceMessage(it, error = true) }
                        state.notice?.let { FinanceMessage(it) }

                        if (registering) {
                            LabeledAuthField(stringResource(R.string.auth_full_name)) {
                                OutlinedTextField(
                                    value = name,
                                    onValueChange = { name = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    placeholder = { Text(stringResource(R.string.auth_full_name_placeholder)) },
                                    singleLine = true,
                                    enabled = !state.busy,
                                    shape = fieldShape,
                                    colors = fieldColors,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                )
                            }
                        }

                        LabeledAuthField(stringResource(R.string.auth_email)) {
                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text(stringResource(R.string.auth_email_placeholder)) },
                                singleLine = true,
                                enabled = !state.busy,
                                shape = fieldShape,
                                colors = fieldColors,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next,
                                ),
                            )
                        }

                        LabeledAuthField(stringResource(R.string.auth_password)) {
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text(stringResource(R.string.auth_password_placeholder)) },
                                singleLine = true,
                                enabled = !state.busy,
                                shape = fieldShape,
                                colors = fieldColors,
                                supportingText = if (registering) {
                                    { Text(stringResource(R.string.auth_password_hint)) }
                                } else null,
                                visualTransformation = if (revealPassword) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(onDone = { submit() }),
                                trailingIcon = {
                                    val desc = stringResource(
                                        if (revealPassword) R.string.auth_hide_password else R.string.auth_show_password,
                                    )
                                    IconButton(
                                        onClick = { revealPassword = !revealPassword },
                                        enabled = !state.busy,
                                        modifier = Modifier.semantics { contentDescription = desc },
                                    ) {
                                        PasswordEyeIcon(
                                            visible = revealPassword,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                            )
                        }

                        Spacer(Modifier.height(4.dp))

                        Button(
                            onClick = submit,
                            enabled = !state.busy && valid,
                            shape = fieldShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        ) {
                            Text(
                                stringResource(if (registering) R.string.auth_sign_up else R.string.auth_log_in),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }

                        if (state.busy) {
                            FinanceLoadingState(
                                stringResource(
                                    if (registering) R.string.auth_creating_account else R.string.auth_signing_in,
                                ),
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun AuthSegmentedControl(
    registering: Boolean,
    enabled: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SegmentedTabButton(
                label = stringResource(R.string.auth_log_in),
                active = !registering,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(false) },
            )
            SegmentedTabButton(
                label = stringResource(R.string.auth_sign_up),
                active = registering,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(true) },
            )
        }
    }
}

@Composable
private fun SegmentedTabButton(
    label: String,
    active: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(9.dp)
    Surface(
        modifier = modifier
            .heightIn(min = 42.dp)
            .clip(shape)
            .clickable(enabled = enabled, role = Role.Tab, onClick = onClick)
            .semantics { selected = active },
        shape = shape,
        color = if (active) MaterialTheme.colorScheme.surface else Color.Transparent,
        border = if (active) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)) else null,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LabeledAuthField(label: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}

/** Shield-and-spark mark matching the brand header of the auth reference design. */
@Composable
private fun BrandEmblem(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val shield = Path().apply {
            moveTo(w * 0.22f, h * 0.14f)
            lineTo(w * 0.78f, h * 0.14f)
            quadraticTo(w * 0.86f, h * 0.14f, w * 0.86f, h * 0.24f)
            lineTo(w * 0.86f, h * 0.50f)
            cubicTo(w * 0.86f, h * 0.72f, w * 0.66f, h * 0.84f, w * 0.50f, h * 0.90f)
            cubicTo(w * 0.34f, h * 0.84f, w * 0.14f, h * 0.72f, w * 0.14f, h * 0.50f)
            lineTo(w * 0.14f, h * 0.24f)
            quadraticTo(w * 0.14f, h * 0.14f, w * 0.22f, h * 0.14f)
            close()
        }
        drawPath(shield, color = primary)

        // Inner four-point spark echoing the reference shield mark.
        val cx = w * 0.50f
        val cy = h * 0.48f
        val outer = w * 0.21f
        val inner = w * 0.055f
        val spark = Path().apply {
            moveTo(cx, cy - outer)
            quadraticTo(cx + inner, cy - inner, cx + outer, cy)
            quadraticTo(cx + inner, cy + inner, cx, cy + outer)
            quadraticTo(cx - inner, cy + inner, cx - outer, cy)
            quadraticTo(cx - inner, cy - inner, cx, cy - outer)
            close()
        }
        drawPath(spark, color = onPrimary)
    }
}

/** Subtle rounded-tile geometric backdrop in the top-right corner, matching the reference. */
@Composable
private fun AuthGridBackdrop(modifier: Modifier = Modifier) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val tintColor = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val tile = 58.dp.toPx()
        val gap = 6.dp.toPx()
        val radius = CornerRadius(12.dp.toPx())
        val cols = 4
        val rows = 3
        val startX = size.width - cols * (tile + gap) + tile * 0.25f
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val x = startX + c * (tile + gap)
                val y = r * (tile + gap) - tile * 0.35f
                val alpha = ((c + 1f) / cols) * (1f - r / (rows + 0.5f)) * 0.55f
                drawRoundRect(
                    color = if ((r + c) % 2 == 0) tintColor.copy(alpha = alpha * 0.09f)
                    else lineColor.copy(alpha = alpha * 0.12f),
                    topLeft = Offset(x, y),
                    size = Size(tile, tile),
                    cornerRadius = radius,
                )
                drawRoundRect(
                    color = lineColor.copy(alpha = alpha),
                    topLeft = Offset(x, y),
                    size = Size(tile, tile),
                    cornerRadius = radius,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Transparent),
            ),
        )
    }
}

/** Minimal eye / eye-off vector drawn in-place so no extra icon dependency is needed. */
@Composable
private fun PasswordEyeIcon(visible: Boolean, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val eyePath = Path().apply {
            moveTo(w * 0.08f, h * 0.5f)
            cubicTo(w * 0.24f, h * 0.20f, w * 0.76f, h * 0.20f, w * 0.92f, h * 0.5f)
            cubicTo(w * 0.76f, h * 0.80f, w * 0.24f, h * 0.80f, w * 0.08f, h * 0.5f)
            close()
        }
        drawPath(eyePath, color = tint, style = stroke)
        drawCircle(color = tint, radius = w * 0.14f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
        if (!visible) {
            drawLine(
                color = tint,
                start = Offset(w * 0.16f, h * 0.16f),
                end = Offset(w * 0.84f, h * 0.84f),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

@Preview(name = "Auth Log In light", widthDp = 360, heightDp = 740)
@Preview(name = "Auth Log In dark", widthDp = 360, heightDp = 740, uiMode = 0x20)
@Composable
private fun AuthLoginPreview() {
    FinanceTheme {
        AuthScreen(
            state = AccountsUiState(restoring = false),
            onModeChange = {},
            onSignIn = { _, _ -> },
            onRegister = { _, _, _ -> },
        )
    }
}

@Preview(name = "Auth compact large text", widthDp = 320, heightDp = 640, fontScale = 1.5f)
@Composable
private fun AuthLargeTextPreview() {
    FinanceTheme {
        AuthScreen(
            state = AccountsUiState(restoring = false),
            onModeChange = {},
            onSignIn = { _, _ -> },
            onRegister = { _, _, _ -> },
        )
    }
}
