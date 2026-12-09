package se.dadcoo.glosor.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.horizontalScroll
import se.dadcoo.glosor.data.frDisplayArticle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import se.dadcoo.glosor.audio.Listener
import se.dadcoo.glosor.audio.Speaker
import se.dadcoo.glosor.data.Deck
import se.dadcoo.glosor.data.Direction
import se.dadcoo.glosor.data.Grade
import se.dadcoo.glosor.data.LANGS
import se.dadcoo.glosor.data.Repository
import se.dadcoo.glosor.data.Settings
import se.dadcoo.glosor.data.Word
import se.dadcoo.glosor.learn.AnswerCheck
import se.dadcoo.glosor.learn.Kind
import se.dadcoo.glosor.learn.Scheduler
import se.dadcoo.glosor.learn.SessionBuilder
import se.dadcoo.glosor.learn.Step
import se.dadcoo.glosor.reminders.Reminders

@Composable
fun StudyScreen(
    kind: Kind,
    deckIds: List<String>,
    onlyWordIds: Set<String>?,
    speaker: Speaker,
    onClose: () -> Unit,
    onTrainWords: (deckId: String, wordIds: Set<String>) -> Unit,
) {
    val ctx = LocalContext.current
    val repo = remember { Repository.get(ctx) }
    val data by repo.state.collectAsState()
    val haptic = LocalHapticFeedback.current
    val listener = remember { Listener(ctx) }
    DisposableEffect(Unit) { onDispose { listener.stop() } }

    val queue = remember {
        val decks = deckIds.mapNotNull { repo.deck(it) }
        mutableStateListOf<Step>().apply { addAll(SessionBuilder.build(kind, decks, data.settings, onlyWordIds)) }
    }
    var index by remember { mutableIntStateOf(0) }
    var kan by remember { mutableIntStateOf(0) }
    var osaker by remember { mutableIntStateOf(0) }
    var kanInte by remember { mutableIntStateOf(0) }
    val requeued = remember { mutableMapOf<String, Int>() }
    val wrong = remember { mutableStateListOf<Pair<String, String>>() }
    var finished by remember { mutableStateOf(false) }

    fun wordOf(step: Step): Word? = data.decks.firstOrNull { it.id == step.deckId }?.words?.firstOrNull { it.id == step.wordId }
    fun langOf(step: Step) = data.decks.firstOrNull { it.id == step.deckId }?.lang ?: "eng"

    fun finish(complete: Boolean = true) {
        if (finished) return
        val ids = queue.map { it.deckId }.toSet().ifEmpty { deckIds.toSet() }
        // Ett avbrutet pass räknas för sviten men inte som dagens pass
        repo.markPracticed(ids, kind.key, complete || index + 1 >= queue.size * 0.7)
        val soon = System.currentTimeMillis() + 15 * Scheduler.MINUTE
        val anySoon = repo.state.value.decks.filter { it.id in ids }.any { d ->
            d.words.any { w -> w.introduced && w.producera.step <= 1 && (w.producera.dueAt in 1..soon || w.forsta.dueAt in 1..soon) }
        }
        if (anySoon) Reminders.scheduleTenMinuteCheck(ctx)
        finished = true
    }

    fun next() {
        if (index + 1 >= queue.size) finish() else index++
    }

    fun count(g: Grade, step: Step) {
        when (g) {
            Grade.KAN -> kan++
            Grade.OSAKER -> osaker++
            Grade.KAN_INTE -> kanInte++
        }
        if (g != Grade.KAN && (step.deckId to step.wordId) !in wrong) wrong += step.deckId to step.wordId
        haptic.performHapticFeedback(if (g == Grade.KAN) HapticFeedbackType.TextHandleMove else HapticFeedbackType.LongPress)
    }

    /** Uppdatera ordet utan att röra schemat (uttal, synonymer, sammanhang). */
    fun bump(step: Step, g: Grade, change: (Word) -> Word) {
        val w = repo.deck(step.deckId)?.words?.firstOrNull { it.id == step.wordId }
        if (w != null && g == Grade.KAN) repo.updateWord(step.deckId, change(w))
        count(g, step)
        next()
    }

    fun grade(step: Step, dir: Direction, g: Grade, requeue: Boolean, spelledExact: Boolean = false) {
        val deck = repo.deck(step.deckId) ?: return next()
        val w = deck.words.firstOrNull { it.id == step.wordId } ?: return next()
        var nw = w.with(dir, Scheduler.grade(w.review(dir), g, testDay = deck.testDay))
        if (spelledExact) nw = nw.copy(spelledOk = nw.spelledOk + 1)
        repo.updateWord(deck.id, nw)
        count(g, step)
        // Orden som blev fel kommer tillbaka i samma pass ("repetera ofta")
        val key = step.wordId + dir
        val times = requeued[key] ?: 0
        if (requeue && g != Grade.KAN && times < 3) {
            requeued[key] = times + 1
            val gap = if (g == Grade.KAN_INTE) 3 else 6
            val copy: Step = when (step) {
                is Step.Recall -> step.copy(phase = "Orden som blev fel")
                is Step.Write -> step.copy(phase = "Orden som blev fel")
                else -> step
            }
            queue.add(minOf(index + 1 + gap, queue.size), copy)
        }
        next()
    }

    Column(Modifier.fillMaxSize().background(Palette.Desk).systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (!finished && index > 0) finish(complete = false) else onClose() }) {
                Icon(Icons.Filled.Close, contentDescription = "Avsluta")
            }
            Text(
                if (finished || queue.isEmpty()) "" else queue[index].phase,
                Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = Palette.Ink,
            )
            if (!finished && queue.isNotEmpty()) Text("${index + 1} / ${queue.size}", color = Palette.Pencil, modifier = Modifier.padding(end = 12.dp))
        }
        LinearProgressIndicator(
            progress = { if (finished || queue.isEmpty()) 1f else index.toFloat() / queue.size },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = Palette.Ocean, trackColor = Palette.DeskDark,
        )

        if (queue.isEmpty()) { EmptySession(onClose); return@Column }
        if (finished) {
            Finished(kind, kan, osaker, kanInte, wrong.toList(), data.decks, onClose, onTrainWords, speaker)
            return@Column
        }
        val current = queue[index]
        if (wordOf(current) == null) { LaunchedEffect(index) { next() }; return@Column }

        val st = data.settings
        AnimatedContent(
            targetState = index,
            transitionSpec = { (slideInVertically(tween(320)) { it / 3 } + fadeIn(tween(320))) togetherWith fadeOut(tween(120)) },
            label = "step", modifier = Modifier.weight(1f),
        ) { i ->
            // Bara det aktuella kortet får registrera svar (inte det som håller på att animeras bort)
            fun live(block: () -> Unit) { if (i == index && !finished) block() }
            val s = queue.getOrNull(i) ?: return@AnimatedContent
            val w = wordOf(s) ?: return@AnimatedContent
            val lang = langOf(s)
            val langName = LANGS[lang] ?: "Engelska"
            val remaining = queue.size - i - 1
            val ctxCard = CardCtx(w, lang, langName, i, remaining, speaker, st)
            when (s) {
                is Step.Intro -> IntroStep(ctxCard) { live {
                    val now = System.currentTimeMillis()
                    val cur = repo.deck(s.deckId)?.words?.firstOrNull { it.id == s.wordId } ?: w
                    repo.updateWord(s.deckId, cur.copy(introduced = true, heard = true, learnedAt = if (cur.learnedAt > 0) cur.learnedAt else now,
                        producera = cur.producera.copy(dueAt = now), forsta = cur.forsta.copy(dueAt = now),
                        hora = cur.hora.copy(dueAt = Scheduler.dayStart(Scheduler.today() + 1))))
                    next()
                } }
                is Step.Recall -> RecallStep(ctxCard, s.dir, Triple(kanInte, osaker, kan)) { g -> live { grade(s, s.dir, g, s.requeue) } }
                is Step.Write -> WriteStep(ctxCard, s.mock, s.dictation) { r -> live {
                    grade(s, if (s.dictation) Direction.HORA else Direction.PRODUCERA, r.grade, s.requeue, spelledExact = r.exact)
                } }
                is Step.Pronounce -> PronounceStep(ctxCard, listener) { g -> live { bump(s, g) { it.copy(pronouncedOk = it.pronouncedOk + 1) } } }
                is Step.Synonym -> SynonymStep(ctxCard, Triple(kanInte, osaker, kan)) { g -> live { bump(s, g) { it.copy(synonymOk = it.synonymOk + 1) } } }
                is Step.Cloze -> ClozeStep(ctxCard, s.sentence, onSkip = { live { next() } }) { g -> live { bump(s, g) { it.copy(contextOk = it.contextOk + 1) } } }
                is Step.Gender -> GenderStep(ctxCard) { g -> live { bump(s, g) { it.copy(genderOk = it.genderOk + 1) } } }
                is Step.Sentence -> SentenceStep(ctxCard, onSave = { text -> live {
                    val cur = repo.deck(s.deckId)?.words?.firstOrNull { it.id == s.wordId } ?: w
                    if (text.isNotBlank()) repo.updateWord(s.deckId, cur.copy(ownSentence = text.trim()))
                    next()
                } }, onSkip = { live { next() } })
            }
        }
    }
}

/** Det som alla kortvyer behöver. */
private data class CardCtx(
    val w: Word, val lang: String, val langName: String, val seed: Int, val remaining: Int,
    val speaker: Speaker, val settings: Settings,
)

private const val CARD_RATIO = 1.45f

@Composable
private fun CardArea(remaining: Int, ratio: Float = CARD_RATIO, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp).aspectRatio(ratio)) {
        CardStackBehind(remaining, Modifier.fillMaxSize())
        content()
    }
}

@Composable
private fun SideLabel(text: String) {
    Text(text.uppercase(), fontSize = 11.sp, letterSpacing = 1.5.sp, color = Palette.Pencil,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp))
}

@Composable
private fun BigWord(text: String, modifier: Modifier = Modifier, color: Color = Palette.Ink, max: Int = 44) {
    val size = when {
        text.length > 28 -> (max * 0.6f).sp
        text.length > 16 -> (max * 0.78f).sp
        else -> max.sp
    }
    Text(text, modifier, fontFamily = Hand, fontSize = size, color = color, textAlign = TextAlign.Center, lineHeight = size * 1.05f)
}

/** 🔊 normal takt och 🐢 långsamt – så man hör hur ordet uttalas rätt. */
@Composable
private fun SpeakButtons(text: String, lang: String, speaker: Speaker, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        RoundIcon("🐢") { speaker.speak(text, lang, slow = true) }
        RoundIcon("🔊") { speaker.speak(text, lang) }
    }
}

@Composable
private fun RoundIcon(icon: String, size: Int = 44, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Palette.Ocean.copy(alpha = 0.1f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(icon, fontSize = (size * 0.45f).sp) }
}

@Composable
private fun NoVoiceHint(speaker: Speaker, lang: String) {
    if (speaker.hasVoice(lang) == false) {
        Text("Ingen röst för ${LANGS[lang]?.lowercase()} är installerad – se Inställningar.",
            color = Palette.Osaker, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
    }
}

/** Förklaring, sammanhang och synonymer – visas när djupförståelse/synonymläge är på. */
@Composable
private fun DeepInfo(w: Word, settings: Settings, showContext: Boolean = true, lang: String = "eng") {
    GenderLine(w)
    if (settings.deepMode) {
        val expl = w.explanation.ifBlank { w.sense?.definition ?: "" }
        val pos = if (w.explanation.isBlank()) w.sense?.pos?.takeIf { it.isNotBlank() }?.let { "($it) " + if (lang == "fra") "på engelska: " else "" } ?: "" else ""
        if (expl.isNotBlank()) Text(pos + expl, fontSize = 13.sp, color = Palette.Ink.copy(alpha = 0.8f),
            textAlign = TextAlign.Center, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp))
    }
    if (showContext) {
        val ex = w.contextSentence()
        if (ex.isNotBlank()) Text(highlight(ex, w.term), fontStyle = FontStyle.Italic, color = Palette.Pencil,
            fontSize = 15.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp))
    }
    if (settings.synonymMode) {
        val syn = w.allSynonyms()
        if (syn.isNotEmpty()) Text("≈ " + syn.take(4).joinToString(", "), color = Palette.Ocean, fontSize = 14.sp, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Fetstil på ordet i meningen. */
fun highlight(sentence: String, term: String) = buildAnnotatedString {
    val split = SessionBuilder.clozeSplit(sentence, term)
    if (split == null) append(sentence) else {
        append(split.first)
        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Palette.Ink)) { append(split.second) }
        append(split.third)
    }
}

@Composable
private fun StepColumn(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        content()
    }
}

@Composable
private fun IntroStep(c: CardCtx, onNext: () -> Unit) {
    val w = c.w
    LaunchedEffect(c.seed) { if (c.settings.autoSpeak) c.speaker.speak(w.term, c.lang) }
    StepColumn {
        CardArea(remaining = 0, ratio = if (c.settings.deepMode) 1.05f else CARD_RATIO) {
            PaperCard(Modifier.fillMaxSize().rotate(-0.8f), seed = c.seed) {
                SideLabel("Nytt ord · ${c.langName}")
                Text("NYTT", Modifier.align(Alignment.TopEnd).padding(14.dp).rotate(10f),
                    color = Palette.Margin, fontFamily = Hand, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Column(Modifier.align(Alignment.Center).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BigWord(w.term)
                    Text(w.translation, fontFamily = Hand, fontSize = 26.sp, color = Palette.Ocean, textAlign = TextAlign.Center)
                    DeepInfo(w, c.settings, lang = c.lang)
                }
                SpeakButtons(w.term, c.lang, c.speaker, Modifier.align(Alignment.BottomEnd).padding(10.dp))
            }
        }
        Text("Lyssna, säg ordet högt och läs meningen.", color = Palette.Pencil, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp))
        NoVoiceHint(c.speaker, c.lang)
        Spacer(Modifier.height(20.dp))
        BigButton("Nästa", onNext)
    }
}

@Composable
private fun RecallStep(c: CardCtx, dir: Direction, counts: Triple<Int, Int, Int>, onGrade: (Grade) -> Unit) {
    val w = c.w
    var flipped by remember(c.seed) { mutableStateOf(false) }
    val tone = remember(c.seed) { toneFor(w, dir) }
    LaunchedEffect(c.seed, flipped) {
        val auto = c.settings.autoSpeak
        when {
            dir == Direction.HORA && !flipped -> c.speaker.speak(w.term, c.lang)
            auto && dir == Direction.FORSTA && !flipped -> c.speaker.speak(w.term, c.lang)
            auto && dir == Direction.PRODUCERA && flipped -> c.speaker.speak(w.term, c.lang)
        }
    }
    StepColumn {
        CardArea(c.remaining, ratio = if (c.settings.deepMode) 1.2f else CARD_RATIO) {
            FlipCard(
                flipped = flipped, onTap = { flipped = !flipped }, modifier = Modifier.fillMaxSize(), seed = c.seed,
                swipeEnabled = flipped, onSwipe = onGrade, tone = tone,
                front = {
                    when (dir) {
                        Direction.HORA -> {
                            SideLabel("Framsida · lyssna")
                            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                                RoundIcon("🔊", size = 84) { c.speaker.speak(w.term, c.lang) }
                                Spacer(Modifier.height(8.dp))
                                TextButton(onClick = { c.speaker.speak(w.term, c.lang, slow = true) }) { Text("🐢 Långsamt") }
                                Text("Vad betyder ordet du hör?", fontFamily = Hand, fontSize = 22.sp, color = Palette.Ink)
                            }
                        }
                        Direction.PRODUCERA -> {
                            SideLabel("Framsida · svenska")
                            BigWord(w.translation, Modifier.align(Alignment.Center).padding(horizontal = 20.dp))
                        }
                        Direction.FORSTA -> {
                            SideLabel("Framsida · " + c.langName)
                            BigWord(w.term, Modifier.align(Alignment.Center).padding(horizontal = 20.dp))
                            SpeakButtons(w.term, c.lang, c.speaker, Modifier.align(Alignment.BottomEnd).padding(10.dp))
                        }
                    }
                    Text("tryck för att vända", Modifier.align(Alignment.BottomCenter).padding(10.dp),
                        fontSize = 12.sp, color = Palette.Pencil.copy(alpha = 0.7f))
                },
                back = {
                    SideLabel("Baksida · " + if (dir == Direction.PRODUCERA) c.langName else "svenska")
                    Column(Modifier.align(Alignment.Center).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (dir == Direction.PRODUCERA) {
                            BigWord(w.term, color = Palette.Ocean)
                        } else {
                            BigWord(w.translation, color = Palette.Ocean)
                            Text(w.term, fontFamily = Hand, fontSize = 22.sp, color = Palette.Pencil)
                        }
                        DeepInfo(w, c.settings, lang = c.lang)
                    }
                    SpeakButtons(w.term, c.lang, c.speaker, Modifier.align(Alignment.BottomEnd).padding(10.dp))
                },
            )
        }
        if (!flipped) {
            Text("Försök minnas svaret innan du vänder!", color = Palette.Pencil)
            Spacer(Modifier.height(16.dp))
            BigButton("Vänd kortet") { flipped = true }
        } else {
            Text("Var hamnar kortet? (eller svep det)", color = Palette.Pencil)
            Spacer(Modifier.height(10.dp))
            Piles(counts, onGrade)
        }
    }
}

@Composable
private fun Piles(counts: Triple<Int, Int, Int>, onGrade: (Grade) -> Unit) {
    // Samma ordning som när man sveper: vänster = Kan inte, höger = Kan
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pile(Tones.KanInte, "Svarar fel", "Repetera ofta", counts.first, { onGrade(Grade.KAN_INTE) }, Modifier.weight(1f))
        Pile(Tones.Osaker, "Tvekar", "Repetera snart", counts.second, { onGrade(Grade.OSAKER) }, Modifier.weight(1f))
        Pile(Tones.Kan, "Rätt direkt", "Repetera senare", counts.third, { onGrade(Grade.KAN) }, Modifier.weight(1f))
    }
}

/** Rätt stavning med felaktiga/saknade bokstäver markerade i rött. */
@Composable
private fun SpellingDiff(answer: String, correct: String) {
    val diff = AnswerCheck.letterDiff(answer, correct)
    Text(buildAnnotatedString {
        diff.forEach { (ch, ok) ->
            if (ok) append(ch) else withStyle(SpanStyle(color = Palette.KanInte, textDecoration = TextDecoration.Underline,
                fontWeight = FontWeight.Bold)) { append(ch) }
        }
    }, fontFamily = Hand, fontSize = 40.sp, color = Palette.Ocean, textAlign = TextAlign.Center)
}

@Composable
private fun WriteStep(c: CardCtx, mock: Boolean, dictation: Boolean = false, onDone: (AnswerCheck.Result) -> Unit) {
    val w = c.w
    var field by remember(c.seed) { mutableStateOf(TextFieldValue("")) }
    val text = field.text
    var result by remember(c.seed) { mutableStateOf<AnswerCheck.Result?>(null) }
    var copyField by remember(c.seed) { mutableStateOf(TextFieldValue("")) }
    val copy = copyField.text
    val focus = remember { FocusRequester() }
    LaunchedEffect(c.seed) {
        if (dictation) c.speaker.speak(w.term, c.lang)
        try { focus.requestFocus() } catch (_: Exception) {}
    }
    val synonyms = if (c.settings.synonymMode && !mock) w.allSynonyms() else emptyList()
    val r0 = result
    val correct = if (r0?.article == true) w.term.split('/', ',', ';').first().trim() else AnswerCheck.closestFull(text, w.term)
    val tone = remember(c.seed) { toneFor(w, if (dictation) Direction.HORA else Direction.PRODUCERA) }
    // Rättstavning: efter ett fel skriver man av rätt stavning en gång innan man går vidare
    val mustCopy = !mock && r0 != null && !r0.exact && !r0.synonym
    val copyOk = AnswerCheck.norm(copy) == AnswerCheck.norm(correct)

    fun check() {
        if (result == null) {
            result = AnswerCheck.check(text, w.term, synonyms, c.lang)
            c.speaker.speak(w.term, c.lang)
        }
    }

    StepColumn {
        CardArea(c.remaining) {
            FlipCard(
                flipped = result != null, onTap = {}, modifier = Modifier.fillMaxSize(), seed = c.seed, tone = tone,
                front = {
                    SideLabel(if (dictation) "Diktamen · ${c.langName}" else "Svenska → ${c.langName}")
                    Column(Modifier.align(Alignment.Center).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (dictation) {
                            RoundIcon("🔊", size = 64) { c.speaker.speak(w.term, c.lang) }
                            TextButton(onClick = { c.speaker.speak(w.term, c.lang, slow = true) }) { Text("🐢 Långsamt") }
                        } else BigWord(w.translation)
                        // Det man skriver syns på kortet, som om man skrev på det
                        if (text.isNotBlank()) Text(text, fontFamily = Hand, fontSize = 32.sp, color = Palette.Deep,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                        else if (!mock) Text("_______", fontFamily = Hand, fontSize = 28.sp, color = Palette.Rule, modifier = Modifier.padding(top = 8.dp))
                        if (c.settings.deepMode && !mock) {
                            val ex = w.contextSentence()
                            val split = if (ex.isNotBlank()) SessionBuilder.clozeSplit(ex, w.term) else null
                            if (split != null) Text(split.first + "_____" + split.third, fontStyle = FontStyle.Italic,
                                color = Palette.Pencil, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                },
                back = {
                    val r = result
                    SideLabel("Baksida · " + c.langName)
                    Column(Modifier.align(Alignment.Center).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (r != null) {
                            if (dictation) Text(w.translation, fontFamily = Hand, fontSize = 22.sp, color = Palette.Pencil)
                            val col = when (r.grade) { Grade.KAN -> Palette.Kan; Grade.OSAKER -> Palette.Osaker; Grade.KAN_INTE -> Palette.KanInte }
                            Text(r.message, color = col, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                            if (r.exact || r.synonym || r.article) BigWord(w.term, color = Palette.Ocean)
                            else SpellingDiff(text, correct)
                            GenderLine(w)
                            if (!r.exact && text.isNotBlank()) Text("Du skrev: $text", color = Palette.Pencil, fontFamily = Hand, fontSize = 20.sp,
                                textDecoration = if (r.synonym) null else TextDecoration.LineThrough)
                        }
                    }
                    SpeakButtons(w.term, c.lang, c.speaker, Modifier.align(Alignment.BottomEnd).padding(10.dp))
                },
            )
        }
        OutlinedTextField(
            value = field, onValueChange = { if (result == null) field = it },
            label = { Text("Skriv på ${c.langName.lowercase()}") },
            singleLine = true, readOnly = result != null,
            textStyle = TextStyle(fontFamily = Hand, fontSize = 24.sp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (result == null) check() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).focusRequester(focus),
        )
        if (result == null) AccentBar(c.lang) { ch -> field = insert(field, ch) }
        if (mustCopy) {
            OutlinedTextField(
                value = copyField, onValueChange = { copyField = it },
                label = { Text("Skriv av rätt stavning: $correct") },
                singleLine = true, isError = copy.length >= correct.length && !copyOk,
                textStyle = TextStyle(fontFamily = Hand, fontSize = 24.sp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { val r = result; if (copyOk && r != null) onDone(r) }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
            )
            AccentBar(c.lang) { ch -> copyField = insert(copyField, ch) }
        }
        Spacer(Modifier.height(16.dp))
        val r = result
        when {
            r == null -> BigButton(if (mock) "Svara" else "Vänd och rätta") { check() }
            mustCopy && !copyOk -> {
                BigButton("Skriv av ordet först") {}
                TextButton(onClick = { onDone(r) }) { Text("Hoppa över", color = Palette.Pencil) }
            }
            else -> BigButton("Nästa") { onDone(r) }
        }
    }
}

/** Uttal: lyssna, säg ordet, jämför. Med taligenkänning på enheten kontrolleras uttalet automatiskt. */
@Composable
private fun PronounceStep(c: CardCtx, listener: Listener, onGrade: (Grade) -> Unit) {
    val w = c.w
    val ctx = LocalContext.current
    var status by remember(c.seed) { mutableStateOf<String?>(null) }
    var heardAs by remember(c.seed) { mutableStateOf<String?>(null) }
    var ok by remember(c.seed) { mutableStateOf<Boolean?>(null) }
    var attempts by remember(c.seed) { mutableIntStateOf(0) }
    var listening by remember(c.seed) { mutableStateOf(false) }
    val canRecognize = remember { listener.available() }

    fun start() {
        listening = true; status = "Lyssnar … säg ordet nu"
        listener.listen(c.lang, onResult = { results ->
            listening = false; attempts++
            val target = AnswerCheck.alternatives(w.term)
            val match = results.any { res ->
                val n = AnswerCheck.norm(res)
                target.any { t -> n == t || n.contains(t) || AnswerCheck.levenshtein(n, t) <= 1 }
            }
            heardAs = results.firstOrNull()
            ok = match
            status = if (match) "Rätt uttalat!" else "Inte riktigt än – lyssna och försök igen."
        }, onError = { e -> listening = false; attempts++; status = e })
    }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start() else { status = "Utan mikrofon bedömer du uttalet själv."; attempts = 3 }
    }
    LaunchedEffect(c.seed) { c.speaker.speak(w.term, c.lang) }

    StepColumn {
        CardArea(c.remaining) {
            PaperCard(Modifier.fillMaxSize().rotate(0.5f), seed = c.seed, paper = toneFor(w).paper, accent = toneFor(w).accent) {
                SideLabel("Uttala · ${c.langName}")
                Column(Modifier.align(Alignment.Center).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BigWord(w.term)
                    Text(w.translation, fontFamily = Hand, fontSize = 22.sp, color = Palette.Ocean)
                    heardAs?.let { Text("Det lät som: \"$it\"", color = Palette.Pencil, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp)) }
                }
                SpeakButtons(w.term, c.lang, c.speaker, Modifier.align(Alignment.BottomEnd).padding(10.dp))
            }
        }
        Text("1. Lyssna (gärna långsamt 🐢)   2. Säg ordet högt   3. Jämför", color = Palette.Pencil, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp))
        NoVoiceHint(c.speaker, c.lang)
        status?.let {
            Text(it, color = when (ok) { true -> Palette.Kan; false -> Palette.KanInte; null -> Palette.Ink },
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp), textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(14.dp))
        when {
            ok == true -> BigButton("Nästa") { onGrade(Grade.KAN) }
            canRecognize && attempts < 3 -> {
                BigButton(if (listening) "Lyssnar …" else "🎤 Säg ordet") {
                    if (!listening) {
                        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
                        else mic.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
                TextButton(onClick = { attempts = 3 }) { Text("Bedöm själv i stället", color = Palette.Pencil) }
            }
            else -> {
                Text("Lät ditt uttal likadant?", color = Palette.Ink)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GradeButton("Inte än", Palette.KanInte, Modifier.weight(1f)) { onGrade(Grade.KAN_INTE) }
                    GradeButton("Nästan", Palette.Osaker, Modifier.weight(1f)) { onGrade(Grade.OSAKER) }
                    GradeButton("Likadant", Palette.Kan, Modifier.weight(1f)) { onGrade(Grade.KAN) }
                }
            }
        }
    }
}

@Composable
private fun GradeButton(text: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, colors = ButtonDefaults.buttonColors(containerColor = color), shape = RoundedCornerShape(12.dp),
        modifier = modifier.height(52.dp)) { Text(text, fontWeight = FontWeight.SemiBold) }
}

/** Synonymläge: ge ett annat ord med samma betydelse. */
@Composable
private fun SynonymStep(c: CardCtx, counts: Triple<Int, Int, Int>, onGrade: (Grade) -> Unit) {
    val w = c.w
    var flipped by remember(c.seed) { mutableStateOf(false) }
    val syn = w.allSynonyms().take(4).joinToString(", ")
    val tone = remember(c.seed) { toneFor(w) }
    StepColumn {
        CardArea(c.remaining) {
            FlipCard(
                flipped = flipped, onTap = { flipped = !flipped }, modifier = Modifier.fillMaxSize(), seed = c.seed,
                swipeEnabled = flipped, onSwipe = onGrade, tone = tone,
                front = {
                    SideLabel("Synonym")
                    Column(Modifier.align(Alignment.Center).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Ett annat ord för", color = Palette.Pencil)
                        BigWord(w.term)
                        Text("(${w.translation})", fontFamily = Hand, fontSize = 20.sp, color = Palette.Pencil)
                    }
                },
                back = {
                    SideLabel("Synonymer")
                    Column(Modifier.align(Alignment.Center).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        BigWord(syn, color = Palette.Ocean, max = 34)
                        w.sense?.definition?.let { Text(it, fontSize = 13.sp, color = Palette.Pencil, textAlign = TextAlign.Center) }
                    }
                    SpeakButtons(syn, c.lang, c.speaker, Modifier.align(Alignment.BottomEnd).padding(10.dp))
                },
            )
        }
        if (!flipped) BigButton("Vänd kortet") { flipped = true }
        else Piles(counts, onGrade)
    }
}

/** Djupförståelse: ordet i ett sammanhang – fyll i luckan. */
@Composable
private fun ClozeStep(c: CardCtx, sentence: String, onSkip: () -> Unit, onGrade: (Grade) -> Unit) {
    val w = c.w
    val split = remember(sentence) { SessionBuilder.clozeSplit(sentence, w.term) }
    var field by remember(c.seed) { mutableStateOf(TextFieldValue("")) }
    val text = field.text
    var result by remember(c.seed) { mutableStateOf<Grade?>(null) }
    if (split == null) { LaunchedEffect(c.seed) { onSkip() }; return }
    val answer = split.second
    fun check() {
        if (result != null) return
        val a = AnswerCheck.norm(text)
        result = when {
            a == AnswerCheck.norm(answer) || AnswerCheck.check(text, w.term).exact -> Grade.KAN
            AnswerCheck.levenshtein(a, AnswerCheck.norm(answer)) <= 1 -> Grade.OSAKER
            else -> Grade.KAN_INTE
        }
        c.speaker.speak(sentence, c.lang)
    }
    StepColumn {
        CardArea(c.remaining, ratio = 1.25f) {
            PaperCard(Modifier.fillMaxSize().rotate(-0.4f), seed = c.seed, paper = toneFor(w).paper, accent = toneFor(w).accent) {
                SideLabel("I ett sammanhang")
                Column(Modifier.align(Alignment.Center).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val res = result
                    Text(buildAnnotatedString {
                        append(split.first)
                        if (res == null) withStyle(SpanStyle(color = Palette.Margin)) { append(" _______ ") }
                        else withStyle(SpanStyle(color = if (res == Grade.KAN) Palette.Kan else Palette.KanInte, fontWeight = FontWeight.Bold)) { append(answer) }
                        append(split.third)
                    }, fontFamily = Hand, fontSize = 26.sp, color = Palette.Ink, textAlign = TextAlign.Center, lineHeight = 30.sp)
                    Text("Ledtråd: ${w.translation}", color = Palette.Pencil, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                    if (res != null) DeepInfo(w, c.settings, showContext = false, lang = c.lang)
                }
                if (result != null) SpeakButtons(sentence, c.lang, c.speaker, Modifier.align(Alignment.BottomEnd).padding(10.dp))
            }
        }
        OutlinedTextField(
            value = field, onValueChange = { if (result == null) field = it }, singleLine = true,
            label = { Text("Vilket ord saknas?") }, readOnly = result != null,
            textStyle = TextStyle(fontFamily = Hand, fontSize = 24.sp),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { check() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        )
        if (result == null) AccentBar(c.lang) { ch -> field = insert(field, ch) }
        Spacer(Modifier.height(16.dp))
        val r = result
        if (r == null) BigButton("Rätta") { check() } else BigButton("Nästa") { onGrade(r) }
    }
}

@Composable
private fun SentenceStep(c: CardCtx, onSave: (String) -> Unit, onSkip: () -> Unit) {
    val w = c.w
    var field by remember(c.seed) { mutableStateOf(TextFieldValue(w.ownSentence)) }
    val text = field.text
    val contains = se.dadcoo.glosor.data.containsWord(text, w.term)
    StepColumn {
        CardArea(0) {
            PaperCard(Modifier.fillMaxSize().rotate(0.6f), seed = c.seed, paper = toneFor(w).paper, accent = toneFor(w).accent) {
                SideLabel("Egen mening")
                Column(Modifier.align(Alignment.Center).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BigWord(w.term)
                    Text(w.translation, fontFamily = Hand, fontSize = 22.sp, color = Palette.Ocean)
                    if (text.isNotBlank()) Text(highlight(text, w.term), fontFamily = Hand, fontSize = 20.sp, color = Palette.Ink,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        Text("Hitta på en egen mening med ordet. Egna meningar fastnar bäst!", color = Palette.Pencil,
            textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
        OutlinedTextField(
            value = field, onValueChange = { field = it }, label = { Text("Din mening") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        AccentBar(c.lang) { ch -> field = insert(field, ch) }
        if (text.length > 3 && !contains) Text("Ta med ordet \"${w.term}\" i meningen.", color = Palette.Osaker, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        BigButton("Spara meningen") { if (contains || text.isBlank()) onSave(text) }
        TextButton(onClick = onSkip) { Text("Hoppa över") }
    }
}

@Composable
fun BigButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Palette.Ocean),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).height(56.dp),
    ) { Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun EmptySession(onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(se.dadcoo.glosor.R.drawable.dolphin), null,
            Modifier.size(200.dp, 110.dp))
        Text("Inget att träna just nu", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
        Text("Alla kort ligger i högen \"repetera senare\". Bra jobbat!", color = Palette.Pencil, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        BigButton("Tillbaka", onClose)
    }
}

@Composable
private fun Finished(
    kind: Kind, kan: Int, osaker: Int, kanInte: Int, wrong: List<Pair<String, String>>,
    decks: List<Deck>, onClose: () -> Unit,
    onTrainWords: (String, Set<String>) -> Unit, speaker: Speaker,
) {
    val total = kan + osaker + kanInte
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CardArea(0) {
            PaperCard(Modifier.fillMaxSize().rotate(-1f), seed = 4242) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (kind == Kind.MOCK) {
                        Text("Glosförhör", color = Palette.Pencil)
                        Text("$kan / $total", fontFamily = Hand, fontSize = 56.sp, color = Palette.Margin)
                        Text(when {
                            total == 0 -> ""
                            kan == total -> "Alla rätt! ⭐⭐⭐"
                            kan >= total * 0.8 -> "Mycket bra! ⭐⭐"
                            kan >= total * 0.5 -> "Bra – träna lite till på de som blev fel ⭐"
                            else -> "Kör en runda till på de svåra orden"
                        }, fontFamily = Hand, fontSize = 22.sp, color = Palette.Ink, textAlign = TextAlign.Center)
                    } else {
                        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(se.dadcoo.glosor.R.drawable.dolphin), null,
                            Modifier.size(150.dp, 82.dp))
                        Text("Bra jobbat!", fontFamily = Hand, fontSize = 40.sp, color = Palette.Ocean)
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.padding(top = 8.dp)) {
                            Stat("$kan", "kan", Palette.Kan)
                            Stat("$osaker", "osäker", Palette.Osaker)
                            Stat("$kanInte", "kan inte", Palette.KanInte)
                        }
                    }
                }
            }
        }
        if (kind == Kind.LEARN) {
            Text("Om 10 minuter kommer första minnestestet – vi påminner dig.", color = Palette.Pencil,
                textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
        }
        if (wrong.isNotEmpty()) {
            Text("Ord att öva mer på", fontWeight = FontWeight.SemiBold, color = Palette.Ink, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            wrong.take(12).forEach { (d, id) ->
                val deck = decks.firstOrNull { it.id == d }
                val w = deck?.words?.firstOrNull { it.id == id } ?: return@forEach
                Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 2.dp).clickable { speaker.speak(w.term, deck.lang) }) {
                    Text(w.term, fontFamily = Hand, fontSize = 22.sp, modifier = Modifier.weight(1f), color = Palette.Ink)
                    Text(w.translation, fontFamily = Hand, fontSize = 22.sp, color = Palette.Pencil)
                }
            }
            val first = wrong.first().first
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { onTrainWords(first, wrong.filter { it.first == first }.map { it.second }.toSet()) },
                modifier = Modifier.padding(horizontal = 24.dp)) { Text("Träna på dessa ord nu") }
        }
        Spacer(Modifier.height(16.dp))
        BigButton("Klar", onClose)
    }
}

@Composable
private fun Stat(n: String, label: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(n, fontFamily = Hand, fontSize = 34.sp, color = color)
        Text(label, fontSize = 12.sp, color = Palette.Pencil)
    }
}

/** Accenttangenter för språket – infogas där markören står. */
private val ACCENTS = mapOf(
    "fra" to listOf("é", "è", "ê", "à", "â", "ç", "ù", "û", "ô", "î", "ï", "ë", "œ", "'"),
    "deu" to listOf("ä", "ö", "ü", "ß", "Ä", "Ö", "Ü"),
    "spa" to listOf("á", "é", "í", "ó", "ú", "ñ", "ü", "¿", "¡"),
)

fun insert(v: TextFieldValue, s: String): TextFieldValue {
    val start = v.selection.min; val end = v.selection.max
    val t = v.text.substring(0, start) + s + v.text.substring(end)
    return TextFieldValue(t, androidx.compose.ui.text.TextRange(start + s.length))
}

@Composable
private fun AccentBar(lang: String, onChar: (String) -> Unit) {
    val keys = ACCENTS[lang] ?: return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        keys.forEach { k ->
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Palette.Foam)
                    .clickable { onChar(k) },
                contentAlignment = Alignment.Center,
            ) { Text(k, fontSize = 20.sp, color = Palette.Deep) }
        }
    }
}

/** Franska: "la · femininum" i genusfärg. */
@Composable
fun GenderLine(w: Word) {
    if (w.gender.isEmpty()) return
    val art = se.dadcoo.glosor.data.Dictionary.frArticle(w.term) ?: w.frDisplayArticle() ?: ""
    val color = when (w.gender) { "m" -> Palette.Masc; "f" -> Palette.Fem; else -> Palette.Pencil }
    Text(
        listOf(art, se.dadcoo.glosor.data.genderLabel(w.gender)).filter { it.isNotBlank() }.joinToString(" · "),
        color = color, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp),
    )
}

/** Un eller une? Genus är en del av glosan på franska (un/une fungerar även för ord som börjar på vokal). */
@Composable
private fun GenderStep(c: CardCtx, onGrade: (Grade) -> Unit) {
    val w = c.w
    var answer by remember(c.seed) { mutableStateOf<String?>(null) }
    val correct = w.gender
    val bare = se.dadcoo.glosor.data.Dictionary.frArticle(w.term)?.let { w.term.trim().substring(it.length).trim() } ?: w.term
    val right = if (correct == "m") "un" else "une"
    val definite = w.frDisplayArticle() ?: (if (correct == "m") "le" else "la")
    val tone = remember(c.seed) { toneFor(w) }
    StepColumn {
        CardArea(c.remaining) {
            PaperCard(Modifier.fillMaxSize().rotate(-0.5f), seed = c.seed, paper = tone.paper, accent = tone.accent) {
                SideLabel("Genus")
                Column(Modifier.align(Alignment.Center).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val a = answer
                    Text(buildAnnotatedString {
                        withStyle(SpanStyle(color = when { a == null -> Palette.Pencil; correct == "m" -> Palette.Masc; else -> Palette.Fem },
                            fontWeight = FontWeight.Bold)) { append(if (a == null) "___ " else "$right ") }
                        append(bare)
                    }, fontFamily = Hand, fontSize = 40.sp, color = Palette.Ink, textAlign = TextAlign.Center)
                    Text(w.translation, fontFamily = Hand, fontSize = 22.sp, color = Palette.Pencil)
                    if (a != null) Text(
                        (if (a == correct) "Rätt! " else "Det heter $right $bare – ") +
                            se.dadcoo.glosor.data.genderLabel(correct) + " ($definite${if (definite.endsWith("'")) "" else " "}$bare)",
                        color = if (a == correct) Palette.Kan else Palette.KanInte, fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                }
                SpeakButtons("$right $bare", c.lang, c.speaker, Modifier.align(Alignment.BottomEnd).padding(10.dp))
            }
        }
        val a = answer
        if (a == null) {
            Text("Är ordet maskulinum (un) eller femininum (une)?", color = Palette.Pencil, textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GradeButton("un", Palette.Masc, Modifier.weight(1f)) { answer = "m"; c.speaker.speak("un $bare", c.lang) }
                GradeButton("une", Palette.Fem, Modifier.weight(1f)) { answer = "f"; c.speaker.speak("une $bare", c.lang) }
            }
        } else {
            BigButton("Nästa") { onGrade(if (a == correct) Grade.KAN else Grade.KAN_INTE) }
        }
    }
}
