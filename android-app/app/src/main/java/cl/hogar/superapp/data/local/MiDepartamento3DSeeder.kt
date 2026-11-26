package cl.hogar.superapp.data.local

/**
 * Reemplaza el placeholder `seedSample3DApartmentAndStock` en `MainActivityAndScreens.kt`
 * con los 8 sectores reales y los 28 muebles/espacios de almacenamiento reconstruidos
 * a partir de tu video recorrido del departamento.
 */
object MiDepartamento3DSeeder {

    suspend fun seedRealApartment3D(dao: HogarDao, homeId: String = "depto_principal") {
        val existingSectors = dao.getSectorsForHomeOnce(homeId).associateBy { it.name }.toMutableMap()
        val existingLocations = dao.getLocationsForHomeOnce(homeId)
            .associateBy { "${it.sectorId}|${it.name}" }
            .toMutableMap()

        suspend fun ensureSector(
            name: String,
            posX: Float,
            posY: Float,
            posZ: Float,
            widthX: Float,
            heightY: Float,
            depthZ: Float,
            colorHex: Long
        ): Long {
            val current = existingSectors[name]
            if (current != null) return current.sectorId
            val id = dao.insertSector(
                SectorEntity(
                    homeId = homeId,
                    name = name,
                    posX = posX,
                    posY = posY,
                    posZ = posZ,
                    widthX = widthX,
                    heightY = heightY,
                    depthZ = depthZ,
                    colorHex = colorHex
                )
            )
            existingSectors[name] = SectorEntity(
                sectorId = id,
                homeId = homeId,
                name = name,
                posX = posX,
                posY = posY,
                posZ = posZ,
                widthX = widthX,
                heightY = heightY,
                depthZ = depthZ,
                colorHex = colorHex
            )
            return id
        }

        suspend fun ensureLocation(
            sectorId: Long,
            name: String,
            subCompartment: String,
            storageType: String,
            relX: Float,
            relY: Float,
            relZ: Float,
            boxWidth: Float,
            boxHeight: Float,
            boxDepth: Float
        ) {
            val key = "$sectorId|$name"
            if (existingLocations.containsKey(key)) return
            val id = dao.insertLocation(
                StorageLocationEntity(
                    homeId = homeId,
                    sectorId = sectorId,
                    name = name,
                    subCompartment = subCompartment,
                    storageType = storageType,
                    relX = relX,
                    relY = relY,
                    relZ = relZ,
                    boxWidth = boxWidth,
                    boxHeight = boxHeight,
                    boxDepth = boxDepth
                )
            )
            existingLocations[key] = StorageLocationEntity(
                locationId = id,
                homeId = homeId,
                sectorId = sectorId,
                name = name,
                subCompartment = subCompartment,
                storageType = storageType,
                relX = relX,
                relY = relY,
                relZ = relZ,
                boxWidth = boxWidth,
                boxHeight = boxHeight,
                boxDepth = boxDepth
            )
        }

        // 1. BALCÓN (Extremo frontal junto al Living)
        val balconId = ensureSector("Balcón", -5.4f, 0f, -2.4f, 1.4f, 2.3f, 3.6f, 0xFFB8A99A)
        ensureLocation(balconId, "Mueble Bajo Mármol", "Cubierta y 2 nichos inferiores", "AMBIENTE", 0.3f, 0f, 0.3f, 0.55f, 0.8f, 1.1f)
        ensureLocation(balconId, "Estante Metálico Gris", "4 niveles (herramientas y cajas)", "AMBIENTE", 0.25f, 0f, 2.7f, 0.5f, 1.75f, 0.85f)
        ensureLocation(balconId, "Cooler Alaska 35L + Caja Roja", "Interior cooler y caja superior", "AMBIENTE", 0.85f, 0f, 2.75f, 0.45f, 0.75f, 0.6f)

        // 2. LIVING (Paredes verde menta)
        val livingId = ensureSector("Living", -4.0f, 0f, -2.4f, 3.8f, 2.4f, 3.6f, 0xFF7FD4BC)
        ensureLocation(livingId, "Rack de TV Oscuro", "Puerta izq (despensa aux), repisas centro (Switch/carpetas), puerta der (Xbox)", "AMBIENTE", 0.3f, 0f, 0.15f, 2.0f, 0.75f, 0.48f)
        ensureLocation(livingId, "Librero Madera Oscura", "Archivadores, libros y parte superior (Router/Toshiba)", "AMBIENTE", 2.35f, 0f, 0.15f, 1.0f, 1.9f, 0.38f)
        ensureLocation(livingId, "Estante Metálico Microondas", "Microondas Recco, nivel superior y archivadores inferiores", "AMBIENTE", 3.4f, 0f, 0.2f, 0.65f, 1.65f, 0.45f)
        ensureLocation(livingId, "Mesa Lateral Sofá Verde", "Cubierta y compartimento con puerta", "AMBIENTE", 0.15f, 0f, 2.85f, 0.55f, 0.65f, 0.55f)

        // 3. COMEDOR (Paredes verde menta, puerta principal)
        val comedorId = ensureSector("Comedor", -0.2f, 0f, -2.4f, 3.6f, 2.4f, 3.6f, 0xFF7FD4BC)
        ensureLocation(comedorId, "Vitrina Esquinera de Madera", "3 cuerpos con vidrio (frascos/aceite), nicho ScanNCut/Impresora y puertas bajas", "AMBIENTE", 0.3f, 0f, 2.85f, 2.1f, 2.05f, 0.52f)
        ensureLocation(comedorId, "Congelador Horizontal Midea", "Canastillo superior y fondo profundo congelados", "CONGELADO", 2.6f, 0f, 2.75f, 0.85f, 0.85f, 0.6f)
        ensureLocation(comedorId, "Cajonera Plástica Café", "3 cajones junto a la puerta principal", "AMBIENTE", 2.85f, 0f, 0.8f, 0.5f, 0.72f, 0.42f)

        // 4. COCINA (Cerámica blanca)
        val cocinaId = ensureSector("Cocina", -0.2f, 0f, -5.2f, 3.2f, 2.4f, 2.8f, 0xFF4FC3F7)
        ensureLocation(cocinaId, "Refrigerador LG (Refrigerado)", "3 bandejas (yogurts, huevos, leches Protein, conservas) + puerta", "REFRIGERADO", 0.15f, 0f, 2.0f, 0.72f, 1.2f, 0.7f)
        ensureLocation(cocinaId, "Refrigerador LG (Freezer Superior)", "Moving Ice Tray, helado, congelados y puerta", "CONGELADO", 0.15f, 1.2f, 2.0f, 0.72f, 0.55f, 0.7f)
        ensureLocation(cocinaId, "Mueble Aéreo Izquierdo", "Herramientas Bauker, sprays y cajas superiores", "AMBIENTE", 0.2f, 1.5f, 0.15f, 0.85f, 0.7f, 0.38f)
        ensureLocation(cocinaId, "Mueble Aéreo Central (Reloj)", "Despensa: 2 repisas de cereales, latas, café y aliños", "AMBIENTE", 1.1f, 1.5f, 0.15f, 0.85f, 0.7f, 0.38f)
        ensureLocation(cocinaId, "Mueble Aéreo Derecho", "Vajilla: platos, bowls, copas y tazas", "AMBIENTE", 2.0f, 1.5f, 0.15f, 0.95f, 0.7f, 0.38f)
        ensureLocation(cocinaId, "Bajo Lavaplatos", "Organizador 2 niveles (Quix, Vanish, detergentes y aerosoles)", "QUIMICOS", 1.35f, 0f, 0.15f, 0.95f, 0.82f, 0.58f)
        ensureLocation(cocinaId, "Gabinete Bajo Mesón", "Bowls, sartenes y ollas", "AMBIENTE", 2.35f, 0f, 0.15f, 0.55f, 0.82f, 0.58f)
        ensureLocation(cocinaId, "Repisa Flotante Cocina", "Rallador, cubiertos, cereal", "AMBIENTE", 0.1f, 1.35f, 1.0f, 0.25f, 0.12f, 0.8f)
        ensureLocation(cocinaId, "Verdulero Canastos Azules", "3 canastos (bolsas, papas/verduras, tazas) y tapa superior", "AMBIENTE", 2.6f, 0f, 1.95f, 0.55f, 0.95f, 0.45f)

        // 5. PASILLO
        val pasilloId = ensureSector("Pasillo", 3.4f, 0f, -2.0f, 2.6f, 2.4f, 1.4f, 0xFF7FD4BC)
        ensureLocation(pasilloId, "Cesto Ropa Sucia Bambú", "Esquina frente al baño", "AMBIENTE", 2.05f, 0f, 0.85f, 0.42f, 0.62f, 0.35f)

        // 6. DORMITORIO 1 (PAREDES AZULES)
        val dorm1Id = ensureSector("Dormitorio Azul", 3.4f, 0f, -5.2f, 3.2f, 2.4f, 3.2f, 0xFF5B8AB8)
        ensureLocation(dorm1Id, "Clóset Empotrado Blanco", "Aspiradora, cables/teclado, canasto celeste y ropa", "AMBIENTE", 0.15f, 0f, 2.55f, 1.1f, 2.2f, 0.55f)
        ensureLocation(dorm1Id, "Escritorio PC", "Cubierta y torre inferior", "AMBIENTE", 1.45f, 0f, 2.55f, 1.2f, 0.78f, 0.55f)
        ensureLocation(dorm1Id, "Mueble Estante Documentos", "Carpetas, papeles y cajas", "AMBIENTE", 0.15f, 0f, 0.8f, 0.45f, 0.95f, 0.9f)
        ensureLocation(dorm1Id, "Velador Madera", "Cubierta estación energía y cajones", "AMBIENTE", 0.15f, 0f, 0.15f, 0.45f, 0.6f, 0.42f)

        // 7. DORMITORIO 2 (PAREDES LILA)
        val dorm2Id = ensureSector("Dormitorio Lila", 3.4f, 0f, -0.6f, 3.6f, 2.4f, 3.6f, 0xFFB39DDB)
        ensureLocation(dorm2Id, "Clóset Puertas Correderas", "Columna repisas con canastos negros, colgado y maletero", "AMBIENTE", 0.15f, 0f, 0.15f, 1.9f, 2.25f, 0.58f)
        ensureLocation(dorm2Id, "Modular Madera (TV + Cajas Cafés)", "Cómoda 3 cajones, estantería con cajas plásticas cafés y escritorio", "AMBIENTE", 2.95f, 0f, 0.4f, 0.55f, 1.55f, 2.6f)
        ensureLocation(dorm2Id, "Ropero Independiente Madera", "Repisa superior y barra de colgado", "AMBIENTE", 2.0f, 0f, 2.95f, 1.0f, 2.0f, 0.58f)

        // 8. BAÑO
        val banoId = ensureSector("Baño", 6.0f, 0f, -3.2f, 2.2f, 2.4f, 2.6f, 0xFFE2E8F0)
        ensureLocation(banoId, "Botiquín Aéreo Blanco", "3 repisas (agua oxigenada, cremas, jabones) + parte superior (Colgate/Oral-B)", "QUIMICOS", 1.85f, 1.35f, 1.7f, 0.25f, 0.72f, 0.65f)
        ensureLocation(banoId, "Bajo Lavamanos y Canasto Azul", "Cajas plásticas, fuentes verde/azul y canasto con secador", "QUIMICOS", 1.45f, 0f, 1.55f, 0.65f, 0.82f, 0.85f)
        ensureLocation(banoId, "Esquinero Metálico Ducha", "3 niveles (Shampoo Elvive, cremas y gel)", "QUIMICOS", 0.15f, 1.05f, 0.15f, 0.28f, 0.75f, 0.28f)
    }
}
