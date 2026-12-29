package com.herobot.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.herobot.R
import com.herobot.model.BotResponse
import com.herobot.model.ChatMessage

private val URL_REGEX = Regex("https?://\\S+")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatMessageRow(
    message: ChatMessage,
    isSpeaking: Boolean = false,
    onPlayAudioClick: ((ChatMessage) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isUser = message.type == ChatMessage.Type.USER

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!isUser) {
            Image(
                painter = painterResource(id = R.drawable.img_herobot_avatar),
                contentDescription = "HeroBot avatar",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), CircleShape)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }

        Column(
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            val isRoundtableTurn = !isUser && (
                message.roleTitle?.startsWith("Roundtable", ignoreCase = true) == true ||
                    message.roleTitle?.startsWith("Synthesis", ignoreCase = true) == true
                )
            if (isRoundtableTurn) {
                val isSynthesis = message.roleTitle?.startsWith("Synthesis", ignoreCase = true) == true
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSynthesis) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    modifier = Modifier
                        .padding(start = 2.dp, bottom = 3.dp)
                        .testTag("roundtable_speaker_header")
                ) {
                    Text(
                        text = buildString {
                            append(message.roleTitle.orEmpty())
                            if (!message.modelId.isNullOrBlank()) {
                                append(" • ").append(message.modelId)
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSynthesis) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            val bubbleShape = if (isUser) {
                RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)
            } else {
                RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
            }

            Surface(
                shape = bubbleShape,
                color = if (isUser) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
                tonalElevation = if (isUser) 0.dp else 1.dp,
                shadowElevation = if (isUser) 0.dp else 1.dp,
                modifier = Modifier
                    .then(
                        if (!isUser) {
                            Modifier.border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                shape = bubbleShape
                            )
                        } else {
                            Modifier
                        }
                    )
                    .testTag(if (isUser) "user_message_bubble" else "bot_message_bubble")
            ) {
                if (isUser) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                } else if (message.text.isBlank() && message.isStreaming) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Reasoning…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val linkColor = MaterialTheme.colorScheme.primary
                    val annotatedText = remember(message.text, linkColor) {
                        buildAnnotatedString {
                            append(message.text)
                            URL_REGEX.findAll(message.text).forEach { match ->
                                addLink(
                                    url = LinkAnnotation.Url(
                                        url = match.value,
                                        styles = TextLinkStyles(
                                            style = SpanStyle(
                                                color = linkColor,
                                                textDecoration = TextDecoration.Underline
                                            )
                                        )
                                    ),
                                    start = match.range.first,
                                    end = match.range.last + 1
                                )
                            }
                        }
                    }

                    Text(
                        text = annotatedText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            val showPlayAudio = !message.isStreaming &&
                message.text.isNotBlank() &&
                onPlayAudioClick != null
            val showSourceBadge = !isUser && message.source != null

            if (showPlayAudio || showSourceBadge) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(
                        space = 8.dp,
                        alignment = if (isUser) Alignment.End else Alignment.Start
                    ),
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    modifier = Modifier.padding(
                        start = if (isUser) 0.dp else 4.dp,
                        end = if (isUser) 4.dp else 0.dp,
                        top = 2.dp
                    )
                ) {
                    if (showPlayAudio) {
                        AudioPlaybackButton(
                            messageId = message.id,
                            isSpeaking = isSpeaking,
                            onClick = { onPlayAudioClick?.invoke(message) }
                        )
                    }
                    if (!isUser) {
                        message.source?.let { messageSource ->
                            SourceBadge(
                                source = messageSource,
                                modelId = message.modelId,
                                roleTitle = message.roleTitle,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioPlaybackButton(
    messageId: Long,
    isSpeaking: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isSpeaking) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    }
    val contentColor = if (isSpeaking) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("play_audio_button_$messageId")
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = containerColor,
            tonalElevation = if (isSpeaking) 2.dp else 0.dp
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Icon(
                    imageVector = if (isSpeaking) {
                        Icons.Rounded.Stop
                    } else {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    },
                    contentDescription = stringResource(
                        if (isSpeaking) R.string.stop_audio_cd else R.string.play_audio_cd
                    ),
                    tint = contentColor,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = stringResource(
                        if (isSpeaking) R.string.stop_audio_label else R.string.play_audio_label
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor
                )
            }
        }
    }
}

@Composable
private fun SourceBadge(
    source: BotResponse.Source,
    modelId: String?,
    roleTitle: String?,
    modifier: Modifier = Modifier
) {
    val (bgColor, textColor) = when (source) {
        BotResponse.Source.GEMINI -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f) to
            MaterialTheme.colorScheme.onPrimaryContainer
        BotResponse.Source.DATABASE -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f) to
            MaterialTheme.colorScheme.onSecondaryContainer
        BotResponse.Source.WEB -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f) to
            MaterialTheme.colorScheme.onSecondaryContainer
        BotResponse.Source.LLM -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.8f) to
            MaterialTheme.colorScheme.onTertiaryContainer
        BotResponse.Source.SYSTEM, BotResponse.Source.NONE ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    val labelText = buildString {
        append(source.label)
        if (!roleTitle.isNullOrBlank()) {
            append(" • ").append(roleTitle)
        }
        if (!modelId.isNullOrBlank()) {
            append(" (").append(modelId).append(')')
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .padding(horizontal = 7.dp, vertical = 2.dp)
            .testTag("message_source_badge")
    ) {
        Text(
            text = labelText,
            style = MaterialTheme.typography.labelSmall,
            color = textColor
        )
    }
}
