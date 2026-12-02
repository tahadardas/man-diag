package com.example.core.diagnostic

/**
 * Separates official family, concrete variant and scanner display aliases.
 * Aliases are for search/display only; they never prove hardware compatibility.
 */
data class ModuleRef(val family: String, val variant: String?) {
    /** Variant id or, for a family-level reference, the family itself. */
    val variantOrFamily: String get() = variant ?: family
}

object ModuleAliasRegistry {

    /** alias -> (family, variant). Variant is null for a family-level alias. */
    private val table: Map<String, ModuleRef> = buildMap {
        fun fam(f: String, vararg aliases: String) { (listOf(f) + aliases).forEach { put(it, ModuleRef(f, null)) } }
        fun variant(v: String, f: String) { put(v, ModuleRef(f, v)) }
        fam("EDC"); variant("EDC7", "EDC"); variant("EDC7C3", "EDC"); variant("EDC7C32", "EDC")
        variant("EDC17", "EDC"); variant("EDC17CV42", "EDC")
        fam("ZBR"); variant("ZBR2", "ZBR")
        fam("FFR"); fam("PTM"); fam("EBS"); fam("ABS"); fam("ECAS"); fam("ECAM"); fam("AST")
        fam("TCU"); fam("GS"); fam("RET", "RETARDER"); fam("SCR"); fam("DCU"); fam("OBDU")
        fam("KSM"); fam("TBM"); fam("TPM"); fam("TCO"); fam("INST", "IC"); fam("ICUC"); fam("ICU")
        fam("HVAC"); fam("DOOR"); fam("EHLA"); fam("EMOS"); fam("ESP"); fam("ACC"); fam("ADAS"); fam("OBD")
    }

    /** Longest alias first so EDC17CV42 wins over EDC17 and EDC. */
    val tokenAlternation: String =
        table.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }

    fun resolve(raw: String?): ModuleRef? {
        val key = raw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
        return table[key]
    }

    /** Unknown module strings are preserved verbatim as their own family (never silently remapped). */
    fun resolveOrPreserve(raw: String?): ModuleRef {
        val key = raw?.trim()?.uppercase().orEmpty()
        return resolve(key) ?: ModuleRef(key.ifEmpty { "UNKNOWN" }, null)
    }
}
