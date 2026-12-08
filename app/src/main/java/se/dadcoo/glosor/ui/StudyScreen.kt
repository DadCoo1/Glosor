package se.dadcoo.glosor.ui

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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import se.dadcoo.glosor.audio.Speaker
import se.dadcoo.glosor.data.Direction
import se.dadcoo.glosor.data.Grade
import se.dadcoo.glosor.data.LANGS
import se.dadcoo.glosor.data.Repository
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

    fun finish() {
        val ids = queue.map { it.deckId }.toSet().ifEmpty { deckIds.toSet() }
        repo.markPracticed(ids, kind.key)
        val soon = System.currentTimeMillis() + 15 * Scheduler.MINUTE
        val anySoon = repo.state.value.decks.filter { it.id in ids }.any { d ->
            d.words.any { w -> w.introduced && (w.producera.dueAt in 1..soon || w.forsta.dueAt in 1..soon) && w.producera.step <= 1 }
        }
        if (anySoon) Reminders.scheduleTenMinuteCheck(ctx)
        finished = true
    }

    fun next() {
        if (index + 1 >= queue.size) finish() else index++
    }

    fun grade(step: Step, dir: Direction, g: Grade, requeue: Boolean, spelling: Boolean = false) {
        val deck = repo.deck(step.deckId) ?: return next()
        val w = deck.words.firstOrNull { it.id == step.wordId } ?: return next()
        var nw = w.with(dir, Scheduler.grade(w.review(dir), g, testDay = deck.testDay))
        if (spelling && g == Grade.KAN) nw = nw.copy(spelledOk = nw.spelledOk + 1)
        repo.updateWord(deck.id, nw)
        when (g) {
            Grade.KAN -> kan++
            Grade.OSAKER -> osaker++
            Grade.KAN_INTE -> kanInte++
        }
        if (g != Grade.KAN) wrong += step.deckId to step.wordId
        haptic.performHapticFeedback(if (g == Grade.KAN) HapticFeedbackType.TextHandleMove else HapticFeedbackType.LongPress)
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

    Column(
        Modifier.fillMaxSize().background(Palette.Desk).systemBarsPadding().imePadding()
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (!finished && index > 0) finish() else onClose() }) {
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
            color = Palette.Green, trackColor = Palette.DeskDark,
        )

        if (queue.isEmpty()) {
            EmptySession(onClose)
            return@Column
        }
        if (finished) {
            Finished(kind, kan, osaker, kanInte, wrong.distinct(), data.decks, onClose, onTrainWords, speaker)
            return@Column
        }

        val step = queue[index]
        val word = wordOf(step)
        if (word == null) { LaunchedEffect(index) { next() }; return@Column }
        val lang = langOf(step)
        val langName = LANGS[lang] ?: "Engelska"

        AnimatedContent(
            targetState = index,
            transitionSpec = { (slideInVertically(tween(320)) { it / 3 } + fadeIn(tween(320))) togetherWith fadeOut(tween(120)) },
            label = "step", modifier = Modifier.weight(1f),
        ) { i ->
            val s = queue.getOrNull(i) ?: return@AnimatedContent
            val w = wordOf(s) ?: return@AnimatedContent
            val remaining = queue.size - i - 1
            when (s) {
                is Step.Intro -> IntroStep(w, lang, langName, i, speaker, data.settings.autoSpeak) {
                    repo.updateWord(s.deckId, w.copy(introduced = true, heard = true,
                        producera = w.producera.copy(dueAt = System.currentTimeMillis()),
                        forsta = w.forsta.copy(dueAt = System.currentTimeMillis())))
                    next()
                }
                is Step.Recall -> RecallStep(w, s.dir, lang, langName, i, remaining, speaker, data.settings.autoSpeak, Triple(kanInte, osaker, kan)) { g ->
                    grade(s, s.dir, g, s.requeue)
                }
                is Step.Write -> WriteStep(w, lang, langName, i, remaining, s.mock, speaker) { g ->
                    grade(s, Direction.PRODUCERA, g, s.requeue, spelling = true)
                }
                is Step.Sentence -> SentenceStep(w, i, onSave = { text ->
                    if (text.isNotBlank()) repo.updateWord(s.deckId, w.copy(ownSentence = text.trim()))
                    next()
                }, onSkip = { next() })
            }
        }
    }
}

private const val CARD_RATIO = 1.45f

@Composable
private fun CardArea(remaining: Int, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp).aspectRatio(CARD_RATIO)) {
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
private fun BigWord(text: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = Palette.Ink) {
    val size = when {
        text.length > 28 -> 26.sp
        text.length > 16 -> 34.sp
        else -> 44.sp
    }
    Text(text, modifier, fontFamily = Hand, fontSize = size, color = color, textAlign = TextAlign.Center, lineHeight = size * 1.05f)
}

@Composable
private fun SpeakButton(text: String, lang: String, speaker: Speaker, modifier: Modifier = Modifier) {
    Box(
        modifier.size(44.dp).clip(CircleShape).background(Palette.Green.copy(alpha = 0.1f))
            .clickable { speaker.speak(text, lang) },
        contentAlignment = Alignment.Center,
    ) { Text("🔊", fontSize = 20.sp) }
}

@Composable
private fun IntroStep(w: Word, lang: String, langName: String, seed: Int, speaker: Speaker, autoSpeak: Boolean, onNext: () -> Unit) {
    LaunchedEffect(seed) { if (autoSpeak) speaker.speak(w.term, lang) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        CardArea(remaining = 0) {
            PaperCard(Modifier.fillMaxSize().rotate(-0.8f), seed = seed) {
                SideLabel("Nytt ord · $langName")
                Text("NYTT", Modifier.align(Alignment.TopEnd).padding(14.dp).rotate(10f),
                    color = Palette.Margin, fontFamily = Hand, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Column(Modifier.align(Alignment.Center).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BigWord(w.term)
                    Text(w.translation, fontFamily = Hand, fontSize = 26.sp, color = Palette.Green, textAlign = TextAlign.Center)
                    if (w.example.isNotBlank()) Text(w.example, fontStyle = FontStyle.Italic, color = Palette.Pencil,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                }
                SpeakButton(w.term, lang, speaker, Modifier.align(Alignment.BottomEnd).padding(10.dp))
            }
        }
        Text("Lyssna och säg ordet högt ett par gånger.", color = Palette.Pencil, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp))
        Spacer(Modifier.height(20.dp))
        BigButton("Nästa", onNext)
    }
}

@Composable
private fun RecallStep(
    w: Word, dir: Direction, lang: String, langName: String, seed: Int, remaining: Int,
    speaker: Speaker, autoSpeak: Boolean, counts: Triple<Int, Int, Int>, onGrade: (Grade) -> Unit,
) {
    var flipped by remember(seed) { mutableStateOf(false) }
    val prompt = if (dir == Direction.PRODUCERA) w.translation else w.term
    val answer = if (dir == Direction.PRODUCERA) w.term else w.translation
    val promptLang = if (dir == Direction.PRODUCERA) "Svenska" else langName
    val answerLang = if (dir == Direction.PRODUCERA) langName else "Svenska"
    LaunchedEffect(seed, flipped) {
        if (!autoSpeak) return@LaunchedEffect
        if (dir == Direction.FORSTA && !flipped) speaker.speak(w.term, lang)
        if (dir == Direction.PRODUCERA && flipped) speaker.speak(w.term, lang)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        CardArea(remaining) {
            FlipCard(
                flipped = flipped, onTap = { flipped = !flipped }, modifier = Modifier.fillMaxSize(), seed = seed,
                swipeEnabled = flipped, onSwipe = onGrade,
                front = {
                    SideLabel(promptLang)
                    BigWord(prompt, Modifier.align(Alignment.Center).padding(horizontal = 20.dp))
                    if (dir == Direction.FORSTA) SpeakButton(w.term, lang, speaker, Modifier.align(Alignment.BottomEnd).padding(10.dp))
                    Text("tryck för att vända", Modifier.align(Alignment.BottomCenter).padding(10.dp),
                        fontSize = 12.sp, color = Palette.Pencil.copy(alpha = 0.7f))
                },
                back = {
                    SideLabel(answerLang)
                    Column(Modifier.align(Alignment.Center).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        BigWord(answer, color = Palette.Green)
                        val ex = if (w.ownSentence.isNotBlank()) w.ownSentence else w.example
                        if (ex.isNotBlank()) Text(ex, fontStyle = FontStyle.Italic, color = Palette.Pencil,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                    }
                    SpeakButton(w.term, lang, speaker, Modifier.align(Alignment.BottomEnd).padding(10.dp))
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
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        Pile("Kan inte", "repetera ofta", Palette.KanInte, counts.first, true, { onGrade(Grade.KAN_INTE) })
        Pile("Osäker", "repetera snart", Palette.Osaker, counts.second, true, { onGrade(Grade.OSAKER) })
        Pile("Kan", "repetera senare", Palette.Kan, counts.third, true, { onGrade(Grade.KAN) })
    }
}

@Composable
private fun WriteStep(
    w: Word, lang: String, langName: String, seed: Int, remaining: Int, mock: Boolean,
    speaker: Speaker, onGrade: (Grade) -> Unit,
) {
    var text by remember(seed) { mutableStateOf("") }
    var result by remember(seed) { mutableStateOf<AnswerCheck.Result?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(seed) { try { focus.requestFocus() } catch (_: Exception) {} }
    fun check() {
        if (result == null) {
            result = AnswerCheck.check(text, w.term)
            speaker.speak(w.term, lang)
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        CardArea(remaining) {
            FlipCard(
                flipped = result != null, onTap = {}, modifier = Modifier.fillMaxSize(), seed = seed,
                front = {
                    SideLabel("Svenska → $langName")
                    BigWord(w.translation, Modifier.align(Alignment.Center).padding(horizontal = 20.dp))
                },
                back = {
                    val r = result
                    SideLabel(langName)
                    Column(Modifier.align(Alignment.Center).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (r != null) {
                            val c = when (r.grade) { Grade.KAN -> Palette.Kan; Grade.OSAKER -> Palette.Osaker; Grade.KAN_INTE -> Palette.KanInte }
                            Text(r.message, color = c, fontWeight = FontWeight.SemiBold)
                            BigWord(w.term, color = Palette.Green)
                            if (r.grade != Grade.KAN && text.isNotBlank()) Text("Du skrev: $text", color = Palette.Pencil,
                                fontFamily = Hand, fontSize = 20.sp)
                        }
                    }
                    SpeakButton(w.term, lang, speaker, Modifier.align(Alignment.BottomEnd).padding(10.dp))
                },
            )
        }
        OutlinedTextField(
            value = text, onValueChange = { if (result == null) text = it },
            label = { Text("Skriv på ${langName.lowercase()}") },
            singleLine = true, readOnly = result != null,
            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = Hand, fontSize = 24.sp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (result == null) check() else onGrade(result!!.grade) }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).focusRequester(focus),
        )
        Spacer(Modifier.height(16.dp))
        if (result == null) BigButton(if (mock) "Svara" else "Rätta") { check() }
        else BigButton("Nästa") { onGrade(result!!.grade) }
    }
}

@Composable
private fun SentenceStep(w: Word, seed: Int, onSave: (String) -> Unit, onSkip: () -> Unit) {
    var text by remember(seed) { mutableStateOf(w.ownSentence) }
    val contains = text.contains(w.term.split('/', ',').first().trim().removePrefix("to ").take(5), ignoreCase = true)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        CardArea(0) {
            PaperCard(Modifier.fillMaxSize().rotate(0.6f), seed = seed) {
                SideLabel("Egen mening")
                Column(Modifier.align(Alignment.Center).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BigWord(w.term)
                    Text(w.translation, fontFamily = Hand, fontSize = 22.sp, color = Palette.Green)
                    if (text.isNotBlank()) Text(text, fontFamily = Hand, fontSize = 20.sp, color = Palette.Ink,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        Text("Hitta på en egen mening med ordet. Egna meningar fastnar bäst!", color = Palette.Pencil,
            textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp))
        OutlinedTextField(
            value = text, onValueChange = { text = it }, label = { Text("Din mening") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        if (text.length > 3 && !contains) Text("Tips: ta med ordet \"${w.term}\" i meningen.", color = Palette.Osaker, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        BigButton("Spara meningen") { onSave(text) }
        TextButton(onClick = onSkip) { Text("Hoppa över") }
    }
}

@Composable
fun BigButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Palette.Green),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).height(56.dp),
    ) { Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun EmptySession(onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🎉", fontSize = 56.sp)
        Text("Inget att träna just nu", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
        Text("Alla kort ligger i högen \"repetera senare\". Bra jobbat!", color = Palette.Pencil, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        BigButton("Tillbaka", onClose)
    }
}

@Composable
private fun Finished(
    kind: Kind, kan: Int, osaker: Int, kanInte: Int, wrong: List<Pair<String, String>>,
    decks: List<se.dadcoo.glosor.data.Deck>, onClose: () -> Unit,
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
                        Text("Bra jobbat!", fontFamily = Hand, fontSize = 44.sp, color = Palette.Green)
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
private fun Stat(n: String, label: String, color: androidx.compose.ui.graphics.Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(n, fontFamily = Hand, fontSize = 34.sp, color = color)
        Text(label, fontSize = 12.sp, color = Palette.Pencil)
    }
}
