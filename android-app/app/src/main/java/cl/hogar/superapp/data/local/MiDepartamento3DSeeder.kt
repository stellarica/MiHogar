package cl.hogar.superapp.data.local

object MiDepartamento3DSeeder {
    val sectors = listOf(
        "Living", "Cocina", "Dormitorio", "Baño",
        "Terraza", "Ingreso", "Lavadero", "Despensa"
    )

    val locations = sectors.flatMapIndexed { sectorIndex, sector ->
        val count = if (sectorIndex < 5) 4 else 3
        List(count) { locationIndex ->
            "$sector ${locationIndex + 1}"
        }
    }.take(29)

    suspend fun seed(dao: MiHogarDao, homeId: String) {
        sectors.forEachIndexed { index, name ->
            dao.insertSector(SectorEntity(
                id = "$homeId-sector-$index",
                homeId = homeId,
                name = name,
                locationCount = locations.count { it.startsWith("$name ") }
            ))
        }
    }
}
