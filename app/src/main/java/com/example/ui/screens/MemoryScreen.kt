package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.BlueprintLimits
import com.example.ui.theme.BorderLine
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.CyanBorder
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.ErrorText
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceInput
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val MEMORY_SUGGESTIONS = listOf(
    "Réponds toujours de façon structurée, directe et concrète.",
    "Je préfère des explications simples avec des exemples pratiques.",
    "Tutoie-moi et va droit au but sans longs préambules.",
    "Lorsque je demande du code, privilégie Kotlin et des bonnes pratiques modernes.",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoryScreen(
    memoryNote: String,
    isGuestMode: Boolean = false,
    onSave: suspend (String) -> Result<String>,
    onBackToChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackToChat)

    val scope = rememberCoroutineScope()
    var draft by remember(memoryNote) { mutableStateOf(memoryNote) }
    var saving by remember { mutableStateOf(false) }
    var savedNotice by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(savedNotice) {
        if (savedNotice) {
            delay(2500)
            savedNotice = false
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
    ) {
        Column(modifier = Modifier.widthIn(max = 720.dp)) {
            Text(
                text = stringResource(R.string.memory_eyebrow),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.memory_title),
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (isGuestMode) {
                    "Mode invité : ces consignes s'appliquent uniquement pendant cette session et ne sont pas enregistrées à la fermeture."
                } else {
                    stringResource(R.string.memory_description)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(modifier = Modifier.height(20.dp))

            if (!errorMsg.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ErrorCoral.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, ErrorCoral.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                ) {
                    Text(
                        text = errorMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorText,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceCard.copy(alpha = 0.88f),
                border = BorderStroke(1.dp, BorderLine),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = stringResource(R.string.memory_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = Color(0xFFCFE2F5),
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = draft,
                        onValueChange = { next ->
                            if (next.length <= BlueprintLimits.MEMORY_NOTE_MAX_LENGTH) {
                                savedNotice = false
                                draft = next
                            }
                        },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.memory_placeholder),
                                color = TextMuted,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = SurfaceInput,
                            unfocusedContainerColor = SurfaceInput,
                            focusedBorderColor = CyanBorder,
                            unfocusedBorderColor = BorderLine,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = CyanAccent,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp)
                            .testTag("memory_input"),
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "${draft.length} / ${BlueprintLimits.MEMORY_NOTE_MAX_LENGTH} caractères",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                        if (draft.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    savedNotice = false
                                    draft = ""
                                },
                                modifier = Modifier.testTag("memory_clear_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = stringResource(R.string.memory_clear),
                                    tint = Color(0xFF9BB2C9),
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.size(4.dp))
                                Text(
                                    text = stringResource(R.string.memory_clear),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF9BB2C9),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = stringResource(R.string.memory_suggestions_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MEMORY_SUGGESTIONS.forEach { suggestion ->
                            Surface(
                                onClick = {
                                    savedNotice = false
                                    val clean = draft.trim()
                                    if (!clean.contains(suggestion)) {
                                        val next = if (clean.isEmpty()) "- $suggestion" else "$clean\n- $suggestion"
                                        draft = next.take(BlueprintLimits.MEMORY_NOTE_MAX_LENGTH)
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = SurfaceElevated.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, BorderLine),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = CyanAccent,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = suggestion,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFBDD5EB),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedButton(
                            onClick = onBackToChat,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, BorderLine),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("memory_back_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.memory_back),
                                color = Color(0xFFCFE2F5),
                            )
                        }

                        Button(
                            onClick = {
                                saving = true
                                errorMsg = null
                                savedNotice = false
                                scope.launch {
                                    onSave(draft)
                                        .onSuccess { savedNotice = true }
                                        .onFailure { err ->
                                            errorMsg = err.localizedMessage ?: "Impossible d'enregistrer la mémoire."
                                        }
                                    saving = false
                                }
                            },
                            enabled = !saving,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Transparent,
                                contentColor = Color(0xFF041321),
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .background(
                                    brush = Brush.horizontalGradient(listOf(CyanAccent, ElectricBlue)),
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .testTag("memory_save_button"),
                        ) {
                            if (savedNotice) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = stringResource(R.string.memory_saved),
                                    fontWeight = FontWeight.Bold,
                                )
                            } else {
                                Text(
                                    text = if (saving) stringResource(R.string.memory_saving) else stringResource(R.string.memory_save),
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
