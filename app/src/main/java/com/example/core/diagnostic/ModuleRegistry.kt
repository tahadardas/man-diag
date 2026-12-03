package com.example.core.diagnostic

/**
 * Unit alias registry. Aliases are for search, parsing and display only: two different names
 * are never proof that two control units are compatible.
 */
data class ModuleName(
    /** Name as a distinct unit, e.g. EDC7C32, ZBR2, FFR. */
    val code: String,
    val family: String,
    /** False when [code] only names a family (e.g. "EDC") and says nothing about the variant. */
    val isSpecificVariant: Boolean
)

object ModuleRegistry {

    private data class Unit_(val code: String, val family: String, val specific: Boolean, val aliases: List<String> = emptyList())

    private val units = listOf(
        Unit_("EDC", "EDC", false),
        Unit_("EDC7", "EDC", false),
        Unit_("EDC17", "EDC", false),
        Unit_("EDC7C3", "EDC", true),
        Unit_("EDC7C32", "EDC", true),
        Unit_("EDC17CV42", "EDC", true),
        Unit_("FFR", "FFR", true),
        Unit_("PTM", "PTM", true),
        Unit_("ZBR", "ZBR", true),
        Unit_("ZBR2", "ZBR2", true),
        Unit_("EBS", "EBS", true),
        Unit_("EBS5", "EBS", true),
        Unit_("ABS", "ABS", true),
        Unit_("ECAS", "ECAS", true),
        Unit_("ECAM", "ECAM", true),
        Unit_("AST", "AST", true),
        Unit_("TCU", "TCU", true, listOf("GS")),
        Unit_("ASTRONIC", "ASTRONIC", true, listOf("AS-TRONIC")),
        Unit_("TRAXON", "TRAXON", true),
        Unit_("RETARDER", "RETARDER", true, listOf("RET")),
        Unit_("SCR", "SCR", true),
        Unit_("DCU", "DCU", true),
        Unit_("OBDU", "OBDU", true),
        Unit_("KSM", "KSM", true),
        Unit_("TBM", "TBM", true),
        Unit_("TPM", "TPM", true),
        Unit_("TCO", "TCO", true),
        Unit_("INST", "INST", true, listOf("IC")),
        Unit_("ICU", "ICU", true),
        Unit_("ICUC", "ICUC", true),
        Unit_("HVAC", "HVAC", true),
        Unit_("DOOR", "DOOR", true),
        Unit_("EHLA", "EHLA", true),
        Unit_("EMOS", "EMOS", true),
        Unit_("ESP", "ESP", true),
        Unit_("ACC", "ACC", true),
        Unit_("ADAS", "ADAS", true),
        Unit_("OBD", "OBD", true)
    )

    private val byName: Map<String, Unit_> = buildMap {
        units.forEach { u ->
            put(u.code, u)
            u.aliases.forEach { put(it, u) }
        }
    }

    /** All recognised spellings, longest first so that regex alternation prefers EDC7C32 over EDC. */
    val spellings: List<String> = byName.keys.sortedByDescending { it.length }

    fun resolve(raw: String?): ModuleName? {
        val key = raw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
        val unit = byName[key] ?: byName[key.replace(" ", "")]
            ?: return ModuleName(key, key, true) // unit names found only in imported catalogs are kept as-is
        return ModuleName(unit.code, unit.family, unit.specific)
    }
}
