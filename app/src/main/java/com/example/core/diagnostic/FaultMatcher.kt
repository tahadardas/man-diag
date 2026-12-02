package com.example.core.diagnostic

import com.example.core.model.FaultCodeEntry
import com.example.core.model.FaultCodeSystem
import com.example.core.model.FaultLookupContext
import com.example.core.model.FaultMatchQuality
import com.example.core.model.FaultMatchResult

/**
 * Strict, context-aware catalog matcher. Evaluation order:
 * manufacturer, code system, module family, module variant, generation, engine,
 * software, code, FMI. It never picks an arbitrary entry when several disagree.
 */
/** Precomputed lookup index: canonical code -> entries. Build once per catalog, reuse for every lookup. */
class FaultCatalogIndex(val entries: List<FaultCodeEntry>) {
    val byCode: Map<String, List<FaultCodeEntry>> = entries.groupBy { FaultMatcher.canonicalCode(it.key.code) }
}

object FaultMatcher {

    /** Canonical form used ONLY for matching; rawCode is kept for display. */
    fun canonicalCode(raw: String): String {
        val up = raw.trim().uppercase().replace(Regex("[^A-Z0-9]"), "")
        if (up.startsWith("0X")) return up.removePrefix("0X").trimStart('0').ifEmpty { "0" }
        if (up.isNotEmpty() && up.all { it.isDigit() }) return up.trimStart('0').ifEmpty { "0" }
        return up
    }

    private fun tokens(v: String): Set<String> =
        v.uppercase().split('/', ',', ';', '|', ' ').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    private fun scopeCompatible(entryValue: String, ctxValue: String?): Boolean {
        if (ctxValue.isNullOrBlank()) return true
        val e = entryValue.trim()
        if (e.isEmpty() || e.equals("ALL", true)) return true
        return ctxValue.trim().uppercase() in tokens(e)
    }

    fun match(catalog: List<FaultCodeEntry>, ctx: FaultLookupContext, rawCode: String, fmi: Int?): FaultMatchResult =
        match(FaultCatalogIndex(catalog), ctx, rawCode, fmi)

    fun match(index: FaultCatalogIndex, ctx: FaultLookupContext, rawCode: String, fmi: Int?): FaultMatchResult {
        val canon = canonicalCode(rawCode)
        val warnings = mutableListOf<String>()
        if (canon.isEmpty()) {
            return FaultMatchResult(FaultMatchQuality.NOT_FOUND, null, emptyList(), listOf("كود فارغ"), false)
        }
        val ctxRef = ModuleAliasRegistry.resolve(ctx.moduleVariantId)
            ?: ModuleAliasRegistry.resolve(ctx.moduleFamilyCode)
        val ctxFamily = ctxRef?.family ?: ctx.moduleFamilyCode?.uppercase()
        val ctxVariant = ctxRef?.variant

        // 8 (first, via index). then 1-2. manufacturer + code system
        val sameCode = index.byCode[canon].orEmpty()
        var pool = sameCode.filter {
            it.key.manufacturer.equals(ctx.manufacturer, true) &&
                (ctx.codeSystem == null || it.key.codeSystem == ctx.codeSystem)
        }
        // 3. module family (family of the ISSUING module; aliases never cross families)
        if (ctxFamily != null) {
            pool = pool.filter {
                (ModuleAliasRegistry.resolveOrPreserve(it.key.moduleVariant.ifBlank { it.issuingModuleCode }).family) == ctxFamily
            }
        }
        val byCode = pool
        if (byCode.isEmpty()) {
            val elsewhere = sameCode.isNotEmpty()
            if (elsewhere && ctxFamily != null) {
                warnings.add("الكود موجود في القاعدة لوحدات أخرى فقط — لم يتم استخدام تعريف وحدة مختلفة.")
                return FaultMatchResult(FaultMatchQuality.CONTEXT_MISMATCH, null, emptyList(), warnings, false)
            }
            return FaultMatchResult(FaultMatchQuality.NOT_FOUND, null, emptyList(), warnings, false)
        }

        // 4-7. variant, generation, engine, software compatibility
        val contextOk = byCode.filter { e ->
            val entryRef = ModuleAliasRegistry.resolveOrPreserve(e.key.moduleVariant.ifBlank { e.issuingModuleCode })
            val variantOk = entryRef.variant == null || ctxVariant == null || entryRef.variant == ctxVariant
            variantOk &&
                scopeCompatible(e.key.vehicleGeneration, ctx.vehicleGenerationId) &&
                scopeCompatible(e.key.engineVariant, ctx.engineVariantId) &&
                scopeCompatible(e.key.softwareApplicability, ctx.softwareVersion)
        }
        if (contextOk.isEmpty()) {
            warnings.add("الكود موجود لكن إصدار الوحدة/الجيل/المحرك/البرنامج لا يتطابق مع المركبة.")
            return FaultMatchResult(FaultMatchQuality.CONTEXT_MISMATCH, null, byCode, warnings, false)
        }
        if (ctx.hardwarePartNumber != null) {
            warnings.add("رقم الهاردوير (${ctx.hardwarePartNumber}) غير مقارن: قاعدة البيانات لا تحمل قابلية تطبيق هاردوير بعد.")
        }

        // Prefer entries whose variant is specifically the context's variant.
        val specific = if (ctxVariant != null) contextOk.filter {
            ModuleAliasRegistry.resolveOrPreserve(it.key.moduleVariant.ifBlank { it.issuingModuleCode }).variant == ctxVariant
        } else emptyList()
        val variantPool = specific.ifEmpty { contextOk }
        val variantExact = specific.isNotEmpty() || ctxVariant == null

        // 9. FMI
        val fmiExact = if (fmi != null) variantPool.filter { it.key.fmi == fmi } else emptyList()
        val fmiGeneric = variantPool.filter { it.key.fmi == null }
        val chosen: List<FaultCodeEntry>
        val fmiIsExact: Boolean
        when {
            fmi != null && fmiExact.isNotEmpty() -> { chosen = fmiExact; fmiIsExact = true }
            fmi != null && fmiGeneric.isNotEmpty() -> { chosen = fmiGeneric; fmiIsExact = false }
            fmi != null -> {
                warnings.add("الكود موجود بـ FMI مختلف (${variantPool.mapNotNull { it.key.fmi }.distinct().joinToString()}) عن FMI المقروء ($fmi) — يُعرض تعريف المكون فقط.")
                return FaultMatchResult(FaultMatchQuality.FMI_MISMATCH, null, variantPool, warnings, false)
            }
            else -> { chosen = variantPool; fmiIsExact = false }
        }
        val distinct = chosen.distinctBy { listOf(it.key.moduleVariant, it.key.codeSystem, it.key.fmi, it.key.engineVariant, it.key.vehicleGeneration, it.key.softwareApplicability) }
        if (distinct.size > 1) {
            warnings.add("عدة تعريفات متعارضة (${distinct.size}) ولا توجد معلومات كافية للتمييز — حدّد الوحدة/FMI/نظام الكود.")
            return FaultMatchResult(FaultMatchQuality.AMBIGUOUS, null, distinct, warnings, false)
        }
        val entry = distinct.first()
        val quality = when {
            !variantExact -> FaultMatchQuality.FAMILY_REFERENCE_ONLY
            ctxVariant != null && specific.isEmpty() -> FaultMatchQuality.FAMILY_REFERENCE_ONLY
            fmiIsExact -> FaultMatchQuality.EXACT_VARIANT_AND_FMI
            else -> FaultMatchQuality.EXACT_VARIANT_GENERIC_FMI
        }
        if (quality == FaultMatchQuality.FAMILY_REFERENCE_ONLY) {
            warnings.add("التعريف على مستوى عائلة الوحدة وليس إصدارها (${ctxVariant ?: ""}) — يُعامل كمرجع.")
        }
        if (fmi == null && entry.key.fmi != null) {
            warnings.add("لم يُدخل FMI؛ التعريف الموجود يخص FMI ${entry.key.fmi}.")
        }
        return FaultMatchResult(quality, entry, listOf(entry), warnings, true)
    }

    fun systemFor(code: String, hasSpnPrefix: Boolean, hasModulePrefix: Boolean): FaultCodeSystem? = when {
        code.uppercase().startsWith("0X") -> FaultCodeSystem.HEX_DTC
        code.length == 5 && code[0].uppercaseChar() in "PUBC" && code.drop(1).all { it.isDigit() || it.uppercaseChar() in 'A'..'F' } -> FaultCodeSystem.OBD_P_CODE
        hasSpnPrefix -> FaultCodeSystem.SAE_J1939_SPN
        else -> null
    }
}
