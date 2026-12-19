package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

fun loadBitmapSafely(context: Context, uri: Uri): Bitmap? {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val maxEdge = maxOf(info.size.width, info.size.height)
                if (maxEdge > 1600) {
                    val sample = (maxEdge / 1600).coerceAtLeast(1)
                    decoder.setTargetSampleSize(sample)
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }
    } catch (_: Exception) {
        null
    }
}

fun formatArabicTimestamp(timestamp: Timestamp?): String {
    if (timestamp == null) return "الآن"
    val nowMs = System.currentTimeMillis()
    val thenMs = timestamp.toDate().time
    val diffSec = ((nowMs - thenMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60 -> "الآن"
        diffSec < 3600 -> "منذ ${diffSec / 60} د"
        diffSec < 86400 -> "منذ ${diffSec / 3600} س"
        diffSec < 172800 -> "أمس"
        else -> SimpleDateFormat("yyyy/MM/dd", Locale("ar")).format(timestamp.toDate())
    }
}

/**
 * Lightweight renderer for AI responses containing simple **bold** spans
 * and clean bullet symbols without exposing raw markdown asterisks.
 */
fun formatAiMarkdown(raw: String): AnnotatedString = buildAnnotatedString {
    val cleaned = raw
        .replace(Regex("(?m)^#{1,3}\\s+"), "")
        .replace(Regex("(?m)^[-*]\\s+"), "• ")
    var index = 0
    while (index < cleaned.length) {
        val start = cleaned.indexOf("**", index)
        if (start == -1) {
            append(cleaned.substring(index))
            break
        }
        val end = cleaned.indexOf("**", start + 2)
        if (end == -1) {
            append(cleaned.substring(index))
            break
        }
        append(cleaned.substring(index, start))
        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
        append(cleaned.substring(start + 2, end))
        pop()
        index = end + 2
    }
}

@Composable
fun PrivacySafetyPill(
    text: String = "لا تكتب اسمك أو رقمك الوطني • التوجيه عام ولا يغني عن الطبيب",
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}
