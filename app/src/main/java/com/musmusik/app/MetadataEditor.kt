package com.musmusik.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full manual metadata editor: title, multiple artists, album, year, genre,
 * language and cover (gallery picker or online cover search). Saved with
 * isManuallyEdited = true so the background scanner never touches it again.
 */
class MetadataEditor(
    private val activity: AppCompatActivity,
    private val uri: String,
    private val durationMs: Long,
    private val initial: TrackMeta?,
    private val launchPicker: () -> Unit,
    private val onSaved: () -> Unit
) {
    companion object {
        /** Pending meta awaiting Android 11+ write permission result. */
        @Volatile var pendingWriteUri: String? = null
        @Volatile var pendingWriteMeta: TrackMeta? = null
    }
    private var dialog: AlertDialog? = null
    private var preview: ImageView? = null
    private var pendingCover: ByteArray? = null
    private var currentCoverPath: String = initial?.coverPath.orEmpty()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private fun dp(v: Int): Int = (v * activity.resources.displayMetrics.density).toInt()

    fun show() {
        val current = initial ?: MetadataStore.get(uri) ?: TrackMeta()
        if (current.coverPath.isNotBlank()) currentCoverPath = current.coverPath

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }

        fun addLabel(text: String) {
            val tv = TextView(activity)
            tv.text = text
            tv.textSize = 12f
            tv.setTextColor(0xFF9E9E9E.toInt())
            tv.setPadding(0, dp(8), 0, dp(2))
            root.addView(tv)
        }

        fun makeEdit(value: String, hint: String, inputType: Int = InputType.TYPE_CLASS_TEXT): EditText {
            val e = EditText(activity)
            e.setText(value)
            e.hint = hint
            e.inputType = inputType
            e.setTextColor(0xFFE0E0E0.toInt())
            return e
        }

        fun makeDrop(value: String, items: List<String>): AutoCompleteTextView {
            val e = AutoCompleteTextView(activity)
            e.setText(value)
            e.threshold = 1
            e.setTextColor(0xFFE0E0E0.toInt())
            e.setAdapter(ArrayAdapter(activity, android.R.layout.simple_dropdown_item_1line, items))
            return e
        }

        val titleField = makeEdit(current.title, "Название")
        val artistField = makeEdit(current.artist, "Исполнитель")
        val albumField = makeEdit(current.album, "Альбом")
        val yearField = makeEdit(
            if (current.year > 0) current.year.toString() else "", "Год",
            InputType.TYPE_CLASS_NUMBER
        )
        val genreField = makeDrop(current.genre, GenreNormalizer.all)
        val languageField = makeDrop(current.language, LanguageDetector.all)
        val hintField = makeEdit("", "Напр.: под эту песню Мовсар Евлоев выходит на бои")

        fun addFieldRow(
            label: String,
            field: TextView,
            lookupButtonText: String? = null,
            lookupKind: ManualMetadataLookup.Field? = null
        ) {
            addLabel(label)
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            row.addView(field, LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ))
            if (lookupButtonText != null && lookupKind != null) {
                val btnText = lookupButtonText
                val kind = lookupKind
                val lookupBtn = Button(activity).apply {
                    text = btnText
                    isAllCaps = false
                    minWidth = 0
                    minimumWidth = 0
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                }
                lookupBtn.setOnClickListener {
                    val t = titleField.text.toString().trim()
                    val a = artistField.text.toString().trim()
                    val al = albumField.text.toString().trim()
                    if (t.isBlank()) {
                        Toast.makeText(activity, "Введите название трека", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    lookupBtn.isEnabled = false
                    val oldText = lookupBtn.text
                    lookupBtn.text = "…"
                    scope.launch {
                        val value = withContext(Dispatchers.IO) {
                            try {
                                ManualMetadataLookup.lookup(
                                    kind, t, a, al, durationMs
                                )
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                ""
                            }
                        }
                        if (value.isNotBlank()) {
                            field.setText(value)
                            Toast.makeText(activity, "Поле заполнено", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(activity, "Не удалось найти данные", Toast.LENGTH_SHORT).show()
                        }
                        lookupBtn.isEnabled = true
                        lookupBtn.text = oldText
                    }
                }
                row.addView(lookupBtn, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ))
            }
            root.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }

        addFieldRow("Название трека", titleField)
        addFieldRow(
            "Исполнитель (несколько через запятую)", artistField,
            "🔍", ManualMetadataLookup.Field.ARTIST
        )
        addFieldRow(
            "Альбом", albumField,
            "🔍", ManualMetadataLookup.Field.ALBUM
        )
        addFieldRow(
            "Год выпуска", yearField,
            "🔍", ManualMetadataLookup.Field.YEAR
        )
        addFieldRow(
            "Жанр", genreField,
            "🔍", ManualMetadataLookup.Field.GENRE
        )
        addFieldRow(
            "Язык трека", languageField,
            "🔍 Определить по тексту", ManualMetadataLookup.Field.LANGUAGE
        )
        addLabel("Подсказка / описание для ИИ (контекст)")
        hintField.minLines = 2
        hintField.maxLines = 4
        hintField.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        hintField.setTextColor(0xFFE0E0E0.toInt())
        hintField.setHintTextColor(0xFF808080.toInt())
        root.addView(hintField, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        addLabel("Обложка")
        preview = ImageView(activity).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0xFF2A2A2E.toInt())
            layoutParams = LinearLayout.LayoutParams(dp(112), dp(112))
        }
        preview?.let { root.addView(it) }
        loadPreviewBitmap(currentCoverPath)?.let { preview?.setImageBitmap(it) }

        val coverRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        val galleryBtn = Button(activity).apply {
            text = "Из галереи"
            setOnClickListener { launchPicker() }
        }
        val findBtn = Button(activity).apply {
            text = "Найти обложку по названию"
            setOnClickListener {
                val t = titleField.text.toString().trim()
                val a = artistField.text.toString().trim()
                if (t.isBlank()) {
                    Toast.makeText(activity, "Введите название трека", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                isEnabled = false
                text = "Поиск…"
                scope.launch {
                    val bytes = withContext(Dispatchers.IO) {
                        try {
                            CoverFinder.findBytes(t, a, durationMs)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                    }
                    val bitmap = bytes?.let {
                        try {
                            BitmapFactory.decodeByteArray(it, 0, it.size)
                        } catch (e: Exception) {
                            null
                        }
                    }
                    if (bytes != null && bitmap != null) {
                        pendingCover = bytes
                        preview?.setImageBitmap(bitmap)
                        Toast.makeText(activity, "Обложка найдена", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(activity, "Обложка не найдена", Toast.LENGTH_SHORT).show()
                    }
                    isEnabled = true
                    text = "Найти обложку по названию"
                }
            }
        }
        coverRow.addView(galleryBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        coverRow.addView(findBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f))
        root.addView(coverRow)

        val aiBtn = Button(activity)
        aiBtn.text = "✨ Определить / проверить данные через ИИ"
        aiBtn.isAllCaps = false
        aiBtn.setOnClickListener {
                val t = titleField.text.toString().trim()
                val a = artistField.text.toString().trim()
                val al = albumField.text.toString().trim()
                val y = Regex("\\d{4}").find(yearField.text.toString())?.value?.toIntOrNull() ?: 0
                val g = genreField.text.toString().trim()
                val l = languageField.text.toString().trim()
                val hint = hintField.text.toString().trim()
                aiBtn.isEnabled = false
                aiBtn.text = "ИИ определяет данные…"
                val fileName = AiMetadataVerifier.displayName(activity, uri)
                val currentFields = TrackMeta(
                    title = t, artist = a, album = al, year = y, genre = g, language = l
                )
                scope.launch {
                    var aiCandidates: List<AiMetadataVerifier.AiCandidate> = emptyList()
                    val result = withContext(Dispatchers.IO) {
                        try {
                            val scanTrack = ScanTrack(
                                uri = uri,
                                path = "",
                                displayName = fileName,
                                tagTitle = t,
                                tagArtist = a,
                                tagAlbum = al,
                                tagYear = y,
                                tagGenre = g,
                                duration = durationMs
                            )
                            aiCandidates = try {
                                MetadataRecognizer.collectCandidatesForAi(
                                    activity.applicationContext, scanTrack, currentFields
                                )
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                emptyList()
                            }
                            val prefs = activity.getSharedPreferences("musmusik", android.content.Context.MODE_PRIVATE)
                            val aiKey = prefs.getString(AiRouter.API_KEY, "").orEmpty().trim()
                            val endpoint = AiRouter.resolve(
                                aiKey,
                                prefs.getString(AiRouter.PROVIDER, AiRouter.AUTO).orEmpty(),
                                prefs.getString(AiRouter.BASE_URL, "").orEmpty(),
                                prefs.getString(AiRouter.MODEL, "").orEmpty()
                            )
                            AiMetadataVerifier.verifySingle(
                                AiMetadataVerifier.AiTrackInput(
                                    fileName = fileName,
                                    artist = a,
                                    title = t,
                                    album = al,
                                    year = y,
                                    genre = g,
                                    language = l,
                                    durationMs = durationMs,
                                    candidates = aiCandidates,
                                    hint = hint,
                                    // Allow AI to correct non-empty tag fields during manual
                                    // editing; user-saved manual locks are applied only on save.
                                    manualFields = emptySet()
                                ),
                                aiKey,
                                endpoint
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            null
                        }
                    }
                    if (result == null) {
                        Toast.makeText(
                            activity, AiMetadataVerifier.lastError.ifBlank { "ИИ временно недоступен" },
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        val updated = AiMetadataVerifier.applyResult(
                            currentFields, result, fileName, aiCandidates
                        )
                        val newTitle = updated.title
                        val newArtist = updated.artist
                        val newAlbum = updated.album
                        val newYear = updated.year
                        val newGenre = updated.genre
                        val newLanguage = updated.language
                        titleField.setText(newTitle)
                        artistField.setText(newArtist)
                        albumField.setText(newAlbum)
                        if (newYear > 0) yearField.setText(newYear.toString())
                        if (newGenre.isNotBlank()) genreField.setText(newGenre)
                        if (newLanguage.isNotBlank()) languageField.setText(newLanguage)

                        val nameChanged = newTitle != t || newArtist != a
                        val bytes = if (nameChanged) {
                            withContext(Dispatchers.IO) {
                                try {
                                    CoverFinder.findBytes(newTitle, newArtist, durationMs)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    null
                                }
                            }
                        } else null
                        val bitmap = bytes?.let {
                            try {
                                BitmapFactory.decodeByteArray(it, 0, it.size)
                            } catch (e: Exception) {
                                null
                            }
                        }
                        if (bytes != null && bitmap != null) {
                            pendingCover = bytes
                            preview?.setImageBitmap(bitmap)
                            Toast.makeText(
                                activity, "ИИ определил данные и обновил обложку",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(
                                activity, "Данные определены через ИИ",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    aiBtn.isEnabled = true
                    aiBtn.text = "✨ Определить / проверить данные через ИИ"
                }
        }
        root.addView(aiBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        val scroll = ScrollView(activity).apply { addView(root) }

        val builder = AlertDialog.Builder(activity)
            .setTitle("Редактировать трек")
            .setView(scroll)
            .setPositiveButton("Сохранить", null)
            .setNegativeButton("Отмена", null)

        val d = builder.create()
        dialog = d
        d.setOnDismissListener {
            scope.cancel()
            dialog = null
        }
        d.show()
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val title = titleField.text.toString().trim().replace(Regex("\\s+"), " ")
            if (title.isBlank()) {
                Toast.makeText(activity, "Название не может быть пустым", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val artist = artistField.text.toString().trim().replace(Regex("\\s+"), " ")
            val album = albumField.text.toString().trim().replace(Regex("\\s+"), " ")
            val year = Regex("\\d{4}").find(yearField.text.toString())?.value?.toIntOrNull() ?: 0
            val rawGenre = genreField.text.toString().trim()
            val genre = GenreNormalizer.label(rawGenre)
            val language = languageField.text.toString().trim()

            var coverPath = currentCoverPath
            val bytes = pendingCover
            if (bytes != null) {
                coverPath = MetadataStore.saveCover(activity, uri, bytes)
            }
            val manualLanguage = language.isNotBlank()
            val langGuess = if (manualLanguage) {
                null
            } else {
                LanguageDetector.detectWithConfidence(title, artist, album, genre)
            }
            val finalLanguage = language.ifBlank { langGuess?.language.orEmpty() }
                .ifBlank { LanguageDetector.UNKNOWN }
            fun manualInfo(valuePresent: Boolean): FieldInfo =
                if (valuePresent) FieldInfo.manual() else FieldInfo.unknown()
            val languageInfo = if (manualLanguage) {
                FieldInfo.manual()
            } else if (langGuess != null && langGuess.language.isNotBlank()) {
                val status = when {
                    langGuess.confidence >= 0.85 -> FieldStatus.HIGH
                    langGuess.confidence >= 0.55 -> FieldStatus.NEEDS_REVIEW
                    else -> FieldStatus.NEEDS_REVIEW
                }
                FieldInfo("auto", langGuess.confidence, status, langGuess.method)
            } else FieldInfo.unknown()
            val normalizedGenre = GenreNormalizer.normalize(genre)
            val meta = TrackMeta(
                title = title,
                artist = artist,
                album = album,
                year = year,
                genre = genre,
                language = finalLanguage,
                coverPath = coverPath,
                source = MetadataStore.SOURCE_MANUAL,
                mbid = current.mbid,
                updatedAt = System.currentTimeMillis(),
                manualFields = ManualFields.nonEmpty(
                    title = title, artist = artist, album = album, year = year,
                    genre = genre, language = finalLanguage, coverPath = coverPath
                ),
                verified = true,
                pipelineVersion = MetadataStore.PIPELINE_VERSION,
                genres = if (GenreNormalizer.isReal(normalizedGenre)) listOf(normalizedGenre) else emptyList(),
                languages = if (finalLanguage.isNotBlank() && finalLanguage != LanguageDetector.UNKNOWN) {
                    listOf(finalLanguage)
                } else emptyList(),
                originalYear = if (year > 0) year else current.originalYear,
                editionYear = if (year > 0) year else current.editionYear,
                releaseType = current.releaseType,
                titleInfo = manualInfo(title.isNotBlank()),
                artistInfo = manualInfo(artist.isNotBlank()),
                albumInfo = manualInfo(album.isNotBlank()),
                genreInfo = manualInfo(genre.isNotBlank()),
                yearInfo = manualInfo(year > 0),
                languageInfo = languageInfo,
                needsRetry = false,
                sourceModifiedAt = current.sourceModifiedAt,
                sourceSize = current.sourceSize
            )
            MetadataStore.put(uri, meta, save = true)
            val outcome = TagWriter.writeToFile(activity, uri, meta)
            if (!outcome.updated && outcome.needsConsent &&
                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R
            ) {
                // Ask Android 11+ for permission to modify this file, then write.
                val sender = TagWriter.writeRequestIntentSender(activity, listOf(uri))
                if (sender != null) {
                    try {
                        @Suppress("DEPRECATION")
                        activity.startIntentSenderForResult(
                            sender, 4202, null, 0, 0, 0
                        )
                        pendingWriteUri = uri
                        pendingWriteMeta = meta
                    } catch (e: Exception) {
                        android.util.Log.w("MetadataEditor", "Write request failed", e)
                    }
                }
            }
            try { MetadataStore.backupNow(activity) } catch (_: Exception) {}
            PlayerEngine.onMetadataUpdated(uri)
            val msg = when {
                outcome.embedded -> "Метаданные сохранены в теги файла"
                outcome.updated -> "Метаданные сохранены (теги обновлены)"
                else -> "Метаданные сохранены в кэш"
            }
            Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
            d.dismiss()
            onSaved()
        }
    }

    fun onImagePicked(imageUri: Uri?) {
        if (imageUri == null) return
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                try {
                    activity.contentResolver.openInputStream(imageUri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > 10 * 1024 * 1024) break
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
            if (bytes != null && bytes.isNotEmpty() &&
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size) != null
            ) {
                pendingCover = bytes
                preview?.setImageBitmap(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                Toast.makeText(activity, "Обложка выбрана", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(activity, "Не удалось открыть изображение", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun loadPreviewBitmap(path: String): Bitmap? {
        if (path.isBlank()) return null
        return try {
            if (java.io.File(path).exists()) BitmapFactory.decodeFile(path) else null
        } catch (e: Exception) {
            null
        }
    }
}
