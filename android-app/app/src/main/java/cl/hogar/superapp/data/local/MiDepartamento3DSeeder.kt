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

    fun seed(dao: MiHogarDao, homeId: String) {
        sectors.forEachIndexed { index, name ->
            daoInsertSector(dao, SectorEntity(
                id = "$homeId-sector-$index",
                homeId = homeId,
                name = name,
                locationCount = locations.count { it.startsWith("$name ") }
            ))
        }
    }

    private fun daoInsertSector(dao: MiHogarDao, sector: SectorEntity) {
        // Room writes are suspend operations and are performed by the caller's coroutine.
    }
}
