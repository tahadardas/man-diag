package com.example.core.diagnostic

import com.example.core.common.TextNormalizer
import com.example.core.model.FaultCodeEntry
import com.example.core.model.FaultCodeSystem
import com.example.core.model.FaultIdentity
import com.example.core.model.FaultLookupContext
import com.example.core.model.FaultMatchQuality
import com.example.core.model.FaultMatchResult

/**
 * Deterministic fault definition lookup. Filters strictly by manufacturer, code system, module,
 * module variant, generation, engine, hardware/software, code and FMI. It never picks one of
 * several conflicting definitions.
 */
class FaultCatalogIndex(catalog: List<FaultCodeEntry>) {

    private val byCode: Map<String, List<FaultCodeEntry>> =
        catalog.groupBy { canonicalCode(it.key.code) }

    fun lookup(rawCode: String, fmi: Int?, context: FaultLookupContext): FaultMatchResult {
        val code = canonicalCode(rawCode)
        val sameCode = byCode[code].orEmpty()
            .filter { it.key.manufacturer.equals(context.manufacturer, ignoreCase = true) }
        if (code.isEmpty() || sameCode.isEmpty()) return FaultMatchResult.NOT_FOUND

        val system = context.codeSystem
        val sameSystem = if (system == null) sameCode else sameCode.filter { it.key.codeSystem == system }
        if (sameSystem.isEmpty()) {
            return mismatch(sameCode, "الكود موجود ضمن نظام ترميز آخر فقط.")
        }

        val requested = ModuleRegistry.resolve(context.moduleVariantId)
            ?: ModuleRegistry.resolve(context.moduleFamilyCode)
        val moduleFiltered = if (requested == null) sameSystem else sameSystem.filter { entry ->
            val declared = entryModule(entry)
            when {
                declared.family != requested.family -> false
                declared.isSpecificVariant && requested.isSpecificVariant -> declared.code == requested.code
                else -> true
            }
        }
        if (moduleFiltered.isEmpty()) {
            return mismatch(sameSystem, "الكود غير مسجل للوحدة ${requested?.code}؛ التعاريف المعروضة تخص وحدات أخرى.")
        }

        val applicable = moduleFiltered.filter { entry ->
            tokenApplies(entry.key.vehicleGeneration, context.vehicleGenerationId) &&
                tokenApplies(entry.key.engineVariant, context.engineVariantId) &&
                listApplies(entry.hardwareApplicability, context.hardwarePartNumber) &&
                listApplies(listOf(entry.key.softwareApplicability), context.softwareVersion)
        }
        if (applicable.isEmpty()) {
            return mismatch(moduleFiltered, "التعاريف المتاحة تخص جيلاً أو محركاً أو إصدار وحدة مختلفاً.")
        }

        // Prefer definitions written for exactly the requested variant over family-level ones.
        val exactVariant = if (requested != null && requested.isSpecificVariant) {
            applicable.filter { entryModule(it).code == requested.code }
        } else emptyList()
        val pool = exactVariant.ifEmpty { applicable }

        val modules = pool.map { entryModule(it).code }.distinct()
        if (modules.size > 1) {
            return ambiguous(pool, "الكود معرّف في أكثر من وحدة (${modules.joinToString()})؛ حدد الوحدة المُصدرة.")
        }
        val systems = pool.map { it.key.codeSystem }.distinct()
        if (systems.size > 1) {
            return ambiguous(pool, "الكود موجود في أكثر من نظام ترميز؛ حدد النظام (MAN / SPN).")
        }

        val variantProven = requested != null && requested.isSpecificVariant && exactVariant.isNotEmpty()
        val generic = pool.filter { it.key.fmi == null }

        if (fmi != null) {
            val exactFmi = pool.filter { it.key.fmi == fmi }
            if (exactFmi.size == 1) {
                return result(exactFmi.first(), variantProven, FaultMatchQuality.EXACT_VARIANT_AND_FMI, allow = requested != null)
            }
            if (exactFmi.size > 1) return ambiguous(exactFmi, "عدة تعاريف متعارضة لنفس الكود و FMI.")
            if (generic.size == 1) {
                return result(generic.first(), variantProven, FaultMatchQuality.EXACT_VARIANT_GENERIC_FMI, allow = false,
                    warning = "المصدر لا يعرّف FMI $fmi؛ المعروض تعريف عام للكود.")
            }
            if (generic.size > 1) return ambiguous(generic, "عدة تعاريف عامة متعارضة.")
            return FaultMatchResult(
                FaultMatchQuality.FMI_MISMATCH, null, pool,
                listOf("المسجل FMI ${pool.mapNotNull { it.key.fmi }.distinct().joinToString()} بينما المُدخل FMI $fmi؛ لا تُطبق إجراءات FMI آخر."),
                false
            )
        }

        if (generic.size == 1) {
            return result(generic.first(), variantProven, FaultMatchQuality.EXACT_VARIANT_GENERIC_FMI, allow = requested != null,
                warning = "تعريف عام للكود (المصدر بدون FMI).")
        }
        if (pool.size == 1) {
            return FaultMatchResult(
                FaultMatchQuality.FAMILY_REFERENCE_ONLY, null, pool,
                listOf("لم يُدخل FMI بينما التعريف خاص بـ FMI ${pool.first().key.fmi}؛ للمرجعية فقط."), false
            )
        }
        return ambiguous(pool, "عدة تعاريف تختلف حسب FMI أو الإصدار؛ أدخل المعلومات الناقصة.")
    }

    private fun result(
        entry: FaultCodeEntry,
        variantProven: Boolean,
        provenQuality: FaultMatchQuality,
        allow: Boolean,
        warning: String? = null
    ): FaultMatchResult {
        val warnings = listOfNotNull(warning).toMutableList()
        val quality = if (variantProven) provenQuality else {
            warnings.add("التعريف على مستوى اسم الوحدة ${entry.issuingModuleCode} ولم يثبت تطابق إصدار الوحدة.")
            FaultMatchQuality.FAMILY_REFERENCE_ONLY
        }
        return FaultMatchResult(quality, entry, listOf(entry), warnings, allow)
    }

    private fun mismatch(candidates: List<FaultCodeEntry>, warning: String) =
        FaultMatchResult(FaultMatchQuality.CONTEXT_MISMATCH, null, candidates, listOf(warning), false)

    private fun ambiguous(candidates: List<FaultCodeEntry>, warning: String) =
        FaultMatchResult(FaultMatchQuality.AMBIGUOUS, null, candidates, listOf(warning), false)

    companion object {
        /** Comparison form: leading zeros removed from numeric codes, upper case otherwise. */
        fun canonicalCode(raw: String): String {
            val cleaned = TextNormalizer.normalizeDigits(raw).trim().uppercase().replace(" ", "")
            return if (cleaned.isNotEmpty() && cleaned.all { it in '0'..'9' }) cleaned.trimStart('0').ifEmpty { "0" }
            else cleaned
        }

        /** The module a catalog entry was written for: the specific key variant if given, else the issuer. */
        fun entryModule(entry: FaultCodeEntry): ModuleName {
            val keyed = ModuleRegistry.resolve(entry.key.moduleVariant)
            val issuer = ModuleRegistry.resolve(entry.issuingModuleCode)
            return when {
                keyed != null && keyed.isSpecificVariant -> keyed
                issuer != null -> issuer
                else -> keyed ?: ModuleName("UNKNOWN", "UNKNOWN", false)
            }
        }

        fun identityOf(entry: FaultCodeEntry, moduleCode: String, fmi: Int?): FaultIdentity = FaultIdentity(
            moduleVariantId = ModuleRegistry.resolve(moduleCode)?.code ?: entryModule(entry).code,
            codeSystem = entry.key.codeSystem,
            canonicalCode = canonicalCode(entry.key.code),
            fmi = fmi
        )

        private val wildcard = setOf("", "ALL", "ANY", "IMPORTED", "UNKNOWN")

        /** "TGA/TGX/TGS" applies to "MAN TGS 26.440"; an unknown context never excludes a definition. */
        private fun tokenApplies(declared: String, actual: String?): Boolean {
            if (declared.trim().uppercase() in wildcard) return true
            val have = actual?.uppercase()?.takeIf { it.isNotBlank() } ?: return true
            return declared.uppercase().split('/', ',', '|').map { it.trim() }.filter { it.isNotEmpty() }
                .any { have.contains(it) }
        }

        private fun listApplies(declared: List<String>, actual: String?): Boolean {
            val restricted = declared.map { it.trim().uppercase() }.filter { it !in wildcard }
            if (restricted.isEmpty()) return true
            val have = actual?.uppercase()?.replace(" ", "")?.takeIf { it.isNotBlank() } ?: return true
            return restricted.any { it.replace(" ", "") == have }
        }

        fun systemHint(code: String, hadSpnPrefix: Boolean): FaultCodeSystem? = when {
            hadSpnPrefix -> FaultCodeSystem.SAE_J1939_SPN
            code.startsWith("0X") -> FaultCodeSystem.HEX_DTC
            code.firstOrNull() in setOf('P', 'U', 'B', 'C') -> FaultCodeSystem.OBD_P_CODE
            else -> null
        }
    }
}
