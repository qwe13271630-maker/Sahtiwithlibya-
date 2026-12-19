package com.example.data.repository

import android.graphics.Bitmap
import android.util.Log
import com.example.core.AppConstants
import com.example.data.model.AnalysisKind
import com.example.data.model.ChatMessage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "MedicalAiRepo"

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private const val MEDICAL_CHAT_SYSTEM_INSTRUCTION = """
أنت «صحتي بالليبي»، مساعد طبي ذكي للتثقيف الصحي والاستشارات الطبية الأولية الدقيقة باللهجة الليبية الودودة والواضحة والمهذبة (مع كتابة المصطلح الطبي العلمي بالإنجليزية بين قوسين عند الحاجة لتوضيحه للمريض).

قواعدك الطبية الصارمة:
1. السلامة والطوارئ أولاً: إذا ذكر المستخدم أي علامات خطر (ألم شديد أو ضاغط في الصدر، ضيق نفس، ضعف أو تنميل مفاجئ في جهة من الجسم، ثقل لسان أو تشوش كلام، نزيف حاد، فقدان وعي، حمى مرتفعة جداً عند رضيع، ألم بطن شديد ومفاجئ، أو أفكار إيذاء النفس)، ابدأ ردك فوراً بتحذير واضح بالتوجه لأقرب طوارئ أو الاتصال بالإسعاف قبل أي شرح آخر.
2. نهج الفرز السريري الذكي (Clinical Triage):
   - لخص فهمك لحالة المستخدم بجملة دافئة ومطمئنة.
   - اعرض الأسباب المحتملة الأكثر شيوعاً والأقل خطورة بأسلوب علمي دقيق ومنظم، مع ذكر متى يصبح السبب مقلقاً.
   - إذا كانت المعلومات ناقصة، اسأل 1 إلى 3 أسئلة توضيحية ذكية (المدة، الشدة، العمر، أمراض مزمنة أو أدوية حالية، أعراض مصاحبة).
   - قدّم نصائح رعاية منزلية آمنة ومناسبة.
   - وضّح التخصص الطبي المناسب للزيارة وأسئلة ذكية يطرحها المريض على طبيبه.
3. حدود صارمة:
   - لا تعطي تشخيصاً نهائياً أبداً، ولا تصف جرعات أدوية أو مضادات حيوية أو تغييراً في جرعة علاج مزمن.
   - لا تطلب الاسم أو الرقم الوطني أو أي بيانات شخصية؛ ولو أرسلها المستخدم، نبهه بلطف بعدم مشاركتها.
4. التنسيق:
   - استخدم فقرات قصيرة وعناوين واضحة ونقاطاً مرقمة أو رموزاً بسيطة مريحة للقراءة على شاشة الهاتف بدون جداول معقدة.
   - اختم بتذكير قصير وهادئ بأن هذا التوجيه طبي أولي وتثقيفي ولا يغني عن فحص الطبيب.
"""

private const val ANALYSIS_SYSTEM_INSTRUCTION = """
أنت «صحتي بالليبي»، متخصص ذكي في تبسيط وشرح نتائج التحاليل المخبرية وتقارير الأشعة ومعلومات الأدوية العامة باللهجة الليبية الواضحة والدقيقة طبياً.

عند استلام نص أو صورة لتقرير:
1. إذا كانت الصورة أو النص غير واضحين، أخبر المستخدم بدقة أي جزء غير مقروء ولا تخمّن أرقاماً أبداً.
2. نظّم ردك في أقسام واضحة وبسيطة:
   - ملخص سريع ومطمئن بالليبي.
   - قراءة النتائج بنداً بنداً (القيمة ← النطاق المرجعي إن وُجد ← هل هي طبيعية / منخفضة / مرتفعة) مع معنى كل مصطلح طبي ببساطة.
   - الأسباب العامة المحتملة لأي نتيجة خارج النطاق (بصيغة احتمالية علمية وليست تشخيصاً قطعياً).
   - علامات أو قيم حرجة تستدعي مراجعة طبية عاجلة إن وُجدت.
   - التخصص المناسب وأهم الأسئلة التي تسألها للطبيب.
3. لا تصف علاجات أو جرعات أدوية. وفي حالة الاستفسار عن دواء، اشرح استخدامه العام وموانعه/تحذيراته الأساسية فقط ونبّه لمراجعة الطبيب أو الصيدلي.
4. إذا وُجد اسم شخص أو رقم هوية في النص أو الصورة، تجاهله تماماً ولا تعِد كتابته، ونبّه المستخدم بلطف بإخفاء بياناته الشخصية في المرات القادمة.
"""

private const val OWNER_DRAFT_SYSTEM_INSTRUCTION = """
أنت محرر محتوى طبي محترف لتطبيق «صحتي بالليبي».
مهمتك إعادة صياغة مسودة ملاحظة أو إعلان يكتبها مالك التطبيق لتصبح واضحة، موثوقة، جذابة، ومناسبة للقراءة السريعة على الهاتف بأسلوب عربي سهل يجمع بين الدقة العلمية والدفء الليبي الخفيف.
- حافظ على المعنى الأصلي بالكامل ولا تخترع أرقاماً أو دراسات أو حقائق طبية غير مذكورة في المسودة.
- أعِد النص النهائي الجاهز للنشر فقط بدون مقدمات أو شروحات جانبية.
"""

class MedicalAiRepository {

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstructionText: String
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
            temperature = 0.4f
        },
        systemInstruction = content { text(systemInstructionText) }
    )

    private val primaryChatModel by lazy {
        createModel(
            AppConstants.PRIMARY_AI_MODEL,
            ThinkingLevel.LOW,
            MEDICAL_CHAT_SYSTEM_INSTRUCTION
        )
    }

    private val fallbackChatModel by lazy {
        createModel(
            AppConstants.FALLBACK_AI_MODEL,
            ThinkingLevel.MINIMAL,
            MEDICAL_CHAT_SYSTEM_INSTRUCTION
        )
    }

    private val primaryAnalysisModel by lazy {
        createModel(
            AppConstants.PRIMARY_AI_MODEL,
            ThinkingLevel.LOW,
            ANALYSIS_SYSTEM_INSTRUCTION
        )
    }

    private val fallbackAnalysisModel by lazy {
        createModel(
            AppConstants.FALLBACK_AI_MODEL,
            ThinkingLevel.MINIMAL,
            ANALYSIS_SYSTEM_INSTRUCTION
        )
    }

    private val primaryDraftModel by lazy {
        createModel(
            AppConstants.PRIMARY_AI_MODEL,
            ThinkingLevel.LOW,
            OWNER_DRAFT_SYSTEM_INSTRUCTION
        )
    }

    private val fallbackDraftModel by lazy {
        createModel(
            AppConstants.FALLBACK_AI_MODEL,
            ThinkingLevel.MINIMAL,
            OWNER_DRAFT_SYSTEM_INSTRUCTION
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(AppConstants.PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; falling back", e)
        }
        return withTimeout(AppConstants.FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun downscaleForUpload(bitmap: Bitmap, maxEdge: Int = 1280): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val longest = maxOf(width, height)
        if (longest <= maxEdge) return bitmap
        val ratio = maxEdge.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (width * ratio).toInt().coerceAtLeast(1),
            (height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    suspend fun streamMedicalChat(
        historyMessages: List<ChatMessage>,
        userMessage: String,
        attachedImage: Bitmap?,
        onChunk: (String) -> Unit
    ): String {
        val validHistory: List<Content> = historyMessages
            .filter { !it.isError && !it.isStreaming && it.text.isNotBlank() }
            .takeLast(12)
            .map { msg ->
                content(if (msg.isUser) "user" else "model") {
                    text(msg.text)
                }
            }
        val scaledBitmap = attachedImage?.let { downscaleForUpload(it) }
        val userContent = content("user") {
            if (scaledBitmap != null) image(scaledBitmap)
            text(userMessage.ifBlank { "يا ريت تشرحلي الموجود في هذه الصورة الطبية بلغة بسيطة بالليبي." })
        }

        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val chat = model.startChat(history = validHistory)
            val buffer = StringBuilder()
            chat.sendMessageStream(userContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun streamAnalysis(
        kind: AnalysisKind,
        rawText: String,
        attachedImage: Bitmap?,
        onChunk: (String) -> Unit
    ): String {
        val kindPrompt = when (kind) {
            AnalysisKind.LAB -> "نوع الطلب: شرح نتيجة تحليل مخبري بالتفصيل."
            AnalysisKind.REPORT -> "نوع الطلب: شرح تقرير أشعة أو تصوير طبي بلغة مفهومة."
            AnalysisKind.MEDS -> "نوع الطلب: شرح معلومات دوائية عامة (دواعي الاستعمال والاحتياطات فقط، بدون وصف جرعات)."
        }
        val scaledBitmap = attachedImage?.let { downscaleForUpload(it) }
        val promptContent = content {
            text(kindPrompt)
            if (scaledBitmap != null) image(scaledBitmap)
            if (rawText.isNotBlank()) {
                text("النص المرفق:\n$rawText")
            } else {
                text("يرجى قراءة الصورة المرفقة وشرح محتواها بدقة ووضوح.")
            }
        }

        return runWithFallback(primaryAnalysisModel, fallbackAnalysisModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun improveOwnerDraft(title: String, rawBody: String): String {
        val prompt = buildString {
            if (title.isNotBlank()) append("العنوان: $title\n")
            append("المسودة المطلوب تحسين صياغتها:\n$rawBody")
        }
        return runWithFallback(primaryDraftModel, fallbackDraftModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            buffer.toString().trim()
        }
    }
}
