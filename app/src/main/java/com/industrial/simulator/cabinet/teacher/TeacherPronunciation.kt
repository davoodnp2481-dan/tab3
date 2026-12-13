package com.industrial.simulator.cabinet.teacher

/**
 * Optional pronunciation helper for the neural voice (experimental, switchable in the settings).
 * Persian is written without short vowels, so a speech engine has to guess them. For the teacher's own vocabulary the
 * short vowels are written out (fatha/kasra/damma), and the ezafe (-e) is added between a known noun and the word after it.
 *
 * Honest note: whether the voice honours these marks cannot be proven without listening; that is why it is a switch.
 */
object TeacherPronunciation {
    private const val FATHA = "َ"
    private const val KASRA = "ِ"
    private const val DAMMA = "ُ"

    /** word -> word with short vowels. Joiner (ZWNJ) forms are written the way the teacher texts write them. */
    private val voweled: Map<String, String> = mapOf(
        "مدار" to "مَدار", "مدارآزما" to "مَدارآزما", "فرمان" to "فَرمان", "قدرت" to "قُدرَت", "کنتاکتور" to "کُنتاکتور",
        "بوبین" to "بوبین", "ترمینال" to "تِرمینال", "ترمینال‌ها" to "تِرمینال‌ها", "شستی" to "شَستی", "استارت" to "اِستارت",
        "استپ" to "اِستاپ", "فیوز" to "فیوز", "تایمر" to "تایمر", "بی‌متال" to "بی‌مِتال", "سیم‌کشی" to "سیم‌کِشی",
        "اتصال" to "اِتصال", "ولتاژ" to "وُلتاژ", "جریان" to "جَریان", "ایمنی" to "ایمَنی", "خطا" to "خَطا", "قطعه" to "قَطعه",
        "استاد" to "اُستاد", "هنرجو" to "هُنَرجو", "آزمایشگاه" to "آزمایِشگاه", "درست" to "دُرُست", "اشتباه" to "اِشتِباه",
        "بررسی" to "بَررَسی", "توجه" to "تَوَجُّه", "کنتاکت" to "کُنتاکت", "باز" to "باز", "بسته" to "بَسته", "نول" to "نول",
        "ارت" to "اَرت", "فاز" to "فاز", "موتور" to "موتُر", "راهنمایی" to "راهنمایی", "خودنگهدار" to "خودنِگَهدار",
        "مسیر" to "مَسیر", "ورودی" to "وُرودی", "خروجی" to "خُروجی", "کلید" to "کِلید", "حفاظت" to "حِفاظَت", "سیم" to "سیم",
        "مصرف‌کننده" to "مَصرَف‌کُنَنده", "اضافه‌بار" to "اِضافه‌بار", "کوتاه" to "کوتاه", "چپ‌گرد" to "چَپ‌گَرد", "راست‌گرد" to "راست‌گَرد",
        "ستاره" to "سِتاره", "مثلث" to "مُثَلَّث", "شبیه‌سازی" to "شَبیه‌سازی", "تشخیص" to "تَشخیص", "عیب" to "عِیب",
        "عیب‌یابی" to "عِیب‌یابی", "توضیح" to "تَوضیح", "سؤال" to "سُؤال", "پاسخ" to "پاسُخ", "نقشه" to "نَقشه", "تابلو" to "تابلو",
    )

    /** Nouns that are usually followed by another noun or adjective (ezafe). */
    private val ezafeNouns = setOf(
        "مدار", "فرمان", "قدرت", "کنتاکتور", "بوبین", "ترمینال", "شستی", "اتصال", "ولتاژ", "جریان", "قطعه", "مسیر", "کلید",
        "سیم", "سیم‌کشی", "نقشه", "تابلو", "موتور", "خطا", "علت", "محل", "وضعیت", "حفاظت", "کنتاکت", "شماره", "نوع", "اصول",
    )

    /** Words after which no ezafe is spoken (verbs, particles, conjunctions, pronouns). */
    private val noEzafeAfter = setOf(
        "را", "است", "و", "که", "به", "از", "در", "با", "برای", "می", "نمی", "هم", "یا", "تا", "اگر", "هست", "نیست", "باشد",
        "شد", "شود", "کن", "کنی", "کنید", "بود", "دارد", "دارند", "این", "آن", "همین", "همان", "هر", "چه", "چرا", "چون", "ولی", "اما",
    )

    private val wordRx = Regex("[\\u0600-\\u06FF\\u200c]+|[^\\u0600-\\u06FF\\u200c]+")
    private fun isWord(s: String) = s.isNotEmpty() && s[0].let { it in '؀'..'ۿ' }

    fun apply(text: String): String {
        val parts = wordRx.findAll(text).map { it.value }.toList().toMutableList()
        for (i in parts.indices) {
            val w = parts[i]
            if (!isWord(w)) continue
            val v = voweled[w] ?: continue
            var out = v
            // ezafe: only when a plain space separates it from a following word that is not a particle/verb
            val sep = parts.getOrNull(i + 1)
            val next = parts.getOrNull(i + 2)
            if (w in ezafeNouns && sep == " " && next != null && isWord(next) && next !in noEzafeAfter && !out.endsWith(KASRA)) {
                out += KASRA
            }
            parts[i] = out
        }
        return parts.joinToString("")
    }

    @Volatile private var respellings: Map<String, String> = emptyMap()

    /** Lines "word=how it should be written for the voice"; '#' starts a comment. Always applied (no switch). */
    fun loadRespellings(lines: List<String>) {
        respellings = lines.map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") && it.contains('=') }
            .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
    }

    fun respell(text: String): String {
        val map = respellings
        if (map.isEmpty()) return text
        return wordRx.replace(text) { m -> if (isWord(m.value)) map[m.value] ?: m.value else m.value }
    }

    /** For tests / info. */
    fun knownWords(): Int = voweled.size
}
