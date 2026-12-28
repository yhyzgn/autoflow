package dev.neo.autoflow.core

/** AutoFlow-owned, unreleased configuration contracts; these do not claim native forms or installed adapters. */
fun canonicalContextConfigurationSpecs(): List<CanonicalSpec> {
    fun field(key: String, type: CanonicalFieldType, limits: CanonicalFieldConstraints) = CanonicalFieldSpec(key, type, limits, CanonicalValue.Unset, defaultKnowledge = CanonicalDefaultKnowledge.UNSET)
    fun enum(key: String, vararg values: String) = field(key, CanonicalFieldType.ENUM, CanonicalFieldConstraints.Enum(values.map { CanonicalEnumOption(it, null, it) }))
    fun integers(key: String, minimum: Long, maximum: Long, count: Int) = field(key, CanonicalFieldType.ARRAY, CanonicalFieldConstraints.Array(CanonicalArrayElementSpec(CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(minimum, maximum)), count))
    fun spec(id: String, family: CanonicalContextFamily, fields: List<CanonicalFieldSpec>) = CanonicalSpec(
        id, CanonicalSpecKind.CONTEXT, specVersion = 1, availability = CanonicalAvailability.CONDITIONAL,
        fields = fields, evidence = listOf("autoflow-owned-unreleased-configuration-contract-v1; runtime adapter unavailable"),
        contextContract = CanonicalContextContract(family, CanonicalTriggerMode.LEVEL, supportsInversion = true),
    )
    return listOf(
        spec("autoflow.config.application", CanonicalContextFamily.APPLICATION, listOf(
            field("applications", CanonicalFieldType.ARRAY, CanonicalFieldConstraints.Array(CanonicalArrayElementSpec(CanonicalFieldType.APP, CanonicalFieldConstraints.App(allowActivity = true)), 100)),
            enum("matching", "foreground", "foreground-or-background"),
        )),
        spec("autoflow.config.day", CanonicalContextFamily.DAY, listOf(
            integers("weekdays", 1, 7, 7), integers("months", 1, 12, 12), integers("monthDays", 1, 31, 31),
            field("timezone", CanonicalFieldType.STRING, CanonicalFieldConstraints.Text(100, false)),
        )),
        spec("autoflow.config.location", CanonicalContextFamily.LOCATION, listOf(
            field("latitude", CanonicalFieldType.DECIMAL, CanonicalFieldConstraints.Decimal("-90", "90")),
            field("longitude", CanonicalFieldType.DECIMAL, CanonicalFieldConstraints.Decimal("-180", "180")),
            field("radiusMetres", CanonicalFieldType.INT, CanonicalFieldConstraints.Integer(1, 1_000_000)),
            enum("provider", "network", "gps", "fused"), enum("precision", "precise-required", "approximate-accepted"),
            enum("transition", "enter", "exit", "both"),
        )),
        spec("autoflow.config.state-boolean-data", CanonicalContextFamily.STATE, listOf(
            field("datum", CanonicalFieldType.REFERENCE, CanonicalFieldConstraints.Reference("data")),
            field("expected", CanonicalFieldType.BOOL, CanonicalFieldConstraints.BooleanValue),
        )),
    )
}

internal fun WorkspaceV3.validateContextConfiguration(context: CanonicalContext) {
    fun value(key: String) = context.params.getValue(key).value
    fun integers(key: String) = (value(key) as CanonicalValue.ArrayValue).values.map { (it as CanonicalValue.IntegerValue).value }
    when (context.specId) {
        "autoflow.config.application" -> {
            val apps = (value("applications") as CanonicalValue.ArrayValue).values
            require(apps.isNotEmpty() && apps.distinct().size == apps.size) { "Applications must be nonempty and unique" }
        }
        "autoflow.config.day" -> {
            listOf("weekdays", "months", "monthDays").forEach { key -> val values = integers(key); require(values.isNotEmpty() && values.distinct().size == values.size) }
            val zone = (value("timezone") as CanonicalValue.StringValue).value
            require(zone == "systemDefault" || runCatching { java.time.ZoneId.of(zone) }.isSuccess) { "Invalid day timezone" }
            val months = integers("months")
            val days = integers("monthDays")
            require(months.all { month -> days.any { it <= java.time.Month.of(month.toInt()).maxLength() } }) { "Day selection contains an impossible month" }
        }
        "autoflow.config.state-boolean-data" -> {
            val reference = value("datum") as CanonicalValue.ReferenceValue
            require(data.single { it.id == reference.targetId }.value is CanonicalValue.BooleanValue) { "State target must contain a boolean value" }
        }
    }
}
