package com.julien_wff.tothehome.domain

import kotlinx.coroutines.flow.Flow

data class TransitLine(
    val id: String,
    val reference: String,
    val code: String,
    val name: String,
    val mode: String,
    val network: String = "",
    val color: String = "",
    val textColor: String = "",
    val rail: Boolean = false,
)

data class TransitStop(val id: String, val name: String, val monitoringRef: String) {
    val stationName get() = name.replace(Regex(" \\([^()]*\\)$"), "")
}

val TransitLine.badgeColors: Pair<String, String>
    get() = if (reference == Journey.Default.line.reference) {
        Journey.Default.line.color to Journey.Default.line.textColor
    } else color to textColor
data class TransitDirection(val id: String, val name: String, val references: Set<String>)

data class Journey(val line: TransitLine, val stop: TransitStop, val direction: TransitDirection) {
    init {
        require(line.reference.isNotBlank() && line.code.isNotBlank())
        require(stop.name.isNotBlank() && stop.monitoringRef.isNotBlank())
        require(direction.name.isNotBlank() && direction.references.isNotEmpty())
    }

    companion object {
        val Default = Journey(
            TransitLine("line:IDFM:C01739", "STIF:Line::C01739:", "J", "J", "Transilien",
                color = "D6E579", textColor = "193E30", rail = true),
            TransitStop("", "Asnières-sur-Seine", "STIF:StopArea:SP:43069:"),
            TransitDirection("", "Ermont-Eaubonne", setOf("STIF:StopArea:SP:47898:")),
        )
    }
}

interface JourneyRepository {
    val journey: Flow<Journey>
    suspend fun save(journey: Journey)
}

interface TransitCatalogueRepository {
    suspend fun lines(): List<TransitLine>
    suspend fun stops(line: TransitLine): List<TransitStop>
    suspend fun directions(line: TransitLine): List<TransitDirection>
    suspend fun canonicalStopAreaId(reference: String): String
    suspend fun resolveDirection(direction: TransitDirection): TransitDirection
}
