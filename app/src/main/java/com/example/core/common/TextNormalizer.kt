package com.example.core.common

import java.text.Normalizer

/**
 * Pure Kotlin (KMP-ready) multilingual text normalization for Arabic, English, German,
 * and heavy-duty automotive fault/part codes.
 */
object TextNormalizer {

    private val arabicDiacriticsRegex = Regex("[\u064B-\u065F\u0670\u0640]")

    private val technicalSynonyms: Map<String, List<String>> = mapOf(
        "rail" to listOf("مسطرة", "ضغط مسطرة", "ضغط الوقود العالي", "raildruck", "rail pressure", "common rail", "03776", "03779"),
        "crankshaft" to listOf("كرنك", "دوران الكرنك", "عمود المرفق", "kurbelwelle", "drehzahl", "rpm", "00190"),
        "camshaft" to listOf("كامات", "عمود الكامات", "nockenwelle", "phase"),
        "coolant" to listOf("مياه", "حرارة المياه", "مبرد", "kühlmittel", "ect", "00110"),
        "oil" to listOf("زيت", "ضغط الزيت", "حرارة الزيت", "öldruck", "ölstand", "00100", "03082"),
        "boost" to listOf("تيربو", "شاحن", "ضغط التيربو", "ladedruck", "map", "tmap", "00102"),
        "intake" to listOf("سحب", "هواء السحب", "ladeluft", "iat", "00105"),
        "adblue" to listOf("أدبلو", "ادبلو", "يوريا", "scr", "denoxtronic", "nox"),
        "dpf" to listOf("فلتر البيئة", "ضغط تفاضلي", "differenzdruck", "partikelfilter"),
        "pedal" to listOf("دعسة", "دواسة الوقود", "fahrpedal", "accelerator"),
        "clutch" to listOf("دبرياج", "كلتش", "kupplung"),
        "gearbox" to listOf("قير", "جير", "فتيس", "getriebe", "astronic", "tipmatic", "tcu"),
        "brake" to listOf("فرامل", "مكابح", "ebs", "abs", "bremse"),
        "suspension" to listOf("تعليق", "وسائد هوائية", "بوالين", "ecas", "luftfederung"),
        "can" to listOf("كان", "شبكة كان", "t-can", "m-can", "i-can", "can-bus", "03063"),
        "fuel" to listOf("وقود", "ديزل", "سولار", "kraftstoff", "00094")
    )

    /**
     * Converts Arabic-Indic (٠-٩) and Extended Arabic-Indic (۰-۹) digits to ASCII 0-9.
     * Preserves leading zeros!
     */
    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Normalizes Arabic letters (Alef, Alef Maksura, Ta Marbuta), removes Tashkeel/Tatweel,
     * normalizes Unicode NFKC, converts digits, and lowercases.
     */
    fun normalizeForSearch(input: String): String {
        val digits = normalizeDigits(input)
        val nfkc = Normalizer.normalize(digits, Normalizer.Form.NFKC)
        val noDiacritics = arabicDiacriticsRegex.replace(nfkc, "")
        val sb = StringBuilder(noDiacritics.length)
        for (ch in noDiacritics) {
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ى' -> sb.append('ي')
                'ة' -> sb.append('ه')
                'ؤ' -> sb.append('و')
                'ئ' -> sb.append('ي')
                else -> sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString().trim().replace(Regex("\\s+"), " ")
    }

    /**
     * Preserves leading zeros while stripping whitespace and standardizing Arabic digits.
     * Example: " ٠٣٧٧٦ " -> "03776"
     */
    fun normalizeFaultCodePreserveLeadingZeros(raw: String): String {
        val digits = normalizeDigits(raw).trim().uppercase()
        return digits.replace(Regex("[^A-Z0-9]"), "")
    }

    /**
     * Returns expanded synonym tokens for Arabic/English/German technical search.
     */
    fun expandTechnicalSynonyms(normalizedQuery: String): Set<String> {
        val expanded = mutableSetOf(normalizedQuery)
        for ((canonical, variants) in technicalSynonyms) {
            val normVariants = variants.map { normalizeForSearch(it) }
            if (normalizedQuery.contains(canonical) || normVariants.any { normalizedQuery.contains(it) }) {
                expanded.add(canonical)
                expanded.addAll(normVariants)
            }
        }
        return expanded
    }

    /**
     * Guardrail from Section 10: if user types ZPR (common typo/confusion), return ZBR as a
     * non-automatic suggestion only.
     */
    fun getModuleAliasSuggestion(rawQuery: String): String? {
        val upper = normalizeDigits(rawQuery).trim().uppercase()
        return when (upper) {
            "ZPR", "ZPR2" -> "ZBR / ZBR2 (اقتراح محتمل فقط — يرجى التحقق من ملصق الوحدة؛ ZPR ليس اسماً معتمداً لوحدة ZBR)"
            "EGR" -> "EDC (تتم إدارة صمام EGR عبر وحدة المحرك EDC7/EDC17)"
            "BCM" -> "ZBR2 (وحدة الكمبيوتر المركزي في شاحنات MAN TGA/TGS/TGX)"
            "ECU" -> "EDC (وحدة إدارة محرك الديزل الإلكتروني في شاحنات MAN)"
            else -> null
        }
    }
}
