package app.hsocial.mobile.features.sessions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.core.AgentQuestion
import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.QuestionDraft
import app.hsocial.mobile.core.SessionEntry
import app.hsocial.mobile.designsystem.SecondaryRingButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme

/**
 * 智能体提问交互卡片（1:1 复刻 iOS QuestionCard.swift）：
 * 支持 single / multi / boolean / text / number / secret 以及自定义补充说明。
 */
@Composable
fun QuestionCard(
    entry: SessionEntry,
    submitting: Boolean,
    onSubmit: (Map<String, JSONValue>?) -> Unit,
    onReplyInstead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val questions = entry.questions.orEmpty()
    val drafts = remember(entry.id) {
        mutableStateMapOf<String, QuestionDraft>().apply {
            questions.forEach { put(it.id, QuestionDraft(it)) }
        }
    }
    var version by remember(entry.id) { mutableStateOf(0) }

    val allReady = remember(version, questions) {
        questions.all { q -> (drafts[q.id] ?: QuestionDraft(q)).isReady(q) }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(c.card)
                .border(1.dp, c.attentionDot, RoundedCornerShape(24.dp))
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null, tint = c.attentionDot, modifier = Modifier.size(19.dp))
                Text(entry.title?.ifBlank { null } ?: "等你回答", fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                if (questions.size > 1) {
                    Text("${questions.size} 个问题", fontSize = 12.sp, color = c.ink3)
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 330.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (!entry.message.isNullOrBlank()) {
                    Text(entry.message!!, fontSize = 13.5.sp, lineHeight = 19.sp, color = c.ink2)
                }
                questions.forEach { q ->
                    val draft = drafts[q.id] ?: QuestionDraft(q)
                    QuestionField(
                        question = q,
                        draft = draft,
                        onUpdate = { next ->
                            drafts[q.id] = next
                            version++
                        },
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                SecondaryRingButton(
                    onClick = { onSubmit(null) },
                    enabled = !submitting,
                    height = 44.dp,
                    modifier = Modifier.weight(0.8f),
                ) {
                    Text("跳过")
                }
                SolidPrimaryButton(
                    onClick = {
                        val answers = linkedMapOf<String, JSONValue>()
                        questions.forEach { q ->
                            val ans = (drafts[q.id] ?: QuestionDraft(q)).answer(q)
                            if (ans != null) answers[q.id] = ans
                        }
                        onSubmit(answers)
                    },
                    enabled = allReady && !submitting,
                    height = 44.dp,
                    modifier = Modifier.weight(1.4f),
                ) {
                    Text(if (submitting) "提交中…" else "提交回答")
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextButton(onClick = onReplyInstead) {
                Text("改为发消息", fontSize = 13.sp, color = c.ink3)
            }
        }
    }
}

@Composable
private fun QuestionField(
    question: AgentQuestion,
    draft: QuestionDraft,
    onUpdate: (QuestionDraft) -> Unit,
) {
    val c = Theme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!question.header.isNullOrBlank()) {
            Text(question.header!!, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
        }
        if (!question.prompt.isNullOrBlank()) {
            Text(question.prompt!!, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
        }

        when {
            question.isChoice -> {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    question.choices.forEach { opt ->
                        val selected = opt.id in draft.picked
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) c.primaryFill else c.subtle)
                                .border(
                                    width = if (selected) 1.dp else 0.5.dp,
                                    color = if (selected) c.ink else c.lineSubtle,
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .clickable {
                                    val copy = draft.copy()
                                    copy.toggle(opt.id, question)
                                    onUpdate(copy)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                imageVector = if (question.kind == "multi") {
                                    if (selected) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank
                                } else {
                                    if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked
                                },
                                contentDescription = null,
                                tint = if (selected) c.ink else c.ink3,
                                modifier = Modifier.size(19.dp),
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(opt.label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.ink)
                                    if (opt.recommended == true) {
                                        StatusChip("推荐", tone = StatusChipTone.Good)
                                    }
                                }
                                if (!opt.description.isNullOrBlank()) {
                                    Text(opt.description!!, fontSize = 12.sp, color = c.ink3)
                                }
                            }
                        }
                    }
                    if (question.acceptsCustom) {
                        OutlinedTextField(
                            value = draft.custom,
                            onValueChange = { onUpdate(draft.copy(custom = it)) },
                            placeholder = { Text(if (question.kind == "multi") "补充其他选项" else "其他，或补充说明", fontSize = 13.5.sp) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            question.kind == "boolean" -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(true to "是", false to "否").forEach { (value, label) ->
                        val active = draft.flag == value
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) c.inkFill else c.subtle)
                                .clickable { onUpdate(draft.copy(flag = value)) },
                        ) {
                            Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (active) c.onInkFill else c.ink)
                        }
                    }
                }
            }
            else -> {
                OutlinedTextField(
                    value = draft.custom,
                    onValueChange = { onUpdate(draft.copy(custom = it)) },
                    placeholder = { Text(if (question.kind == "number") "输入数字" else "输入回答", fontSize = 13.5.sp) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (question.kind == "number") KeyboardType.Decimal else KeyboardType.Text,
                    ),
                    visualTransformation = if (question.isSecret == true) PasswordVisualTransformation() else VisualTransformation.None,
                    singleLine = question.kind == "number" || question.isSecret == true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
fun AnsweredQuestionView(
    entry: SessionEntry,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val skipped = entry.status == "declined" || entry.status == "skipped" || entry.answers.isNullOrEmpty()
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(c.subtle)
            .border(0.5.dp, c.lineSubtle, RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        Text(if (skipped) "问题已跳过" else "你的回答", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
        entry.questions.orEmpty().forEachIndexed { idx, q ->
            if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
            if (!q.prompt.isNullOrBlank()) {
                Text(q.prompt!!, fontSize = 13.sp, color = c.ink2)
            }
            Text(entry.answerText(q) ?: "未填写", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.ink)
        }
    }
}
