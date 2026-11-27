package cl.hogar.superapp.data.ocr_and_sync

import cl.hogar.superapp.data.local.PurchaseRequestEntity
import cl.hogar.superapp.data.local.RequestItemsCodec
import cl.hogar.superapp.data.local.RequestScope
import cl.hogar.superapp.data.local.RequestStatus
import cl.hogar.superapp.data.local.RequestedShoppingItem
import cl.hogar.superapp.data.local.formatStockQuantity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class LiderReceiptOcrTest {

    private fun rotateSegment(
        text: String,
        xStart: Float,
        xEnd: Float,
        yCenter: Float,
        charHeight: Float,
        angleDeg: Float
    ): OcrTextSegment {
        val rad = (angleDeg * PI / 180.0).toFloat()
        val cx0 = (xStart + xEnd) * 0.5f
        val pivotX = 350f
        val pivotY = 400f
        val dx = cx0 - pivotX
        val dy = yCenter - pivotY
        val rx = pivotX + dx * cos(rad) - dy * sin(rad)
        val ry = pivotY + dx * sin(rad) + dy * cos(rad)
        return OcrTextSegment(
            text = text,
            cx = rx,
            cy = ry,
            width = (xEnd - xStart).coerceAtLeast(8f),
            trueHeight = charHeight,
            angleRad = rad
        )
    }

    @Test
    fun reconstructsAndParsesTilted16ItemLiderReceipt() {
        val rowSpecs = listOf(
            listOf(220f to 420f to "SUC: AV. DIEZ DE JULIO #1625"),
            listOf(220f to 415f to "SANTIAGO - REG.METROPOLITANA"),
            listOf(240f to 390f to "RUT: 76.134.946-5"),
            listOf(180f to 365f to "Bol. Electronica:", 370f to 475f to "001339960426", 480f to 570f to "Caja: 0087"),
            listOf(180f to 320f to "Fecha: 13/11/2026", 400f to 540f to "Hora: 12:53:47"),
            listOf(180f to 440f to "0078742259963 GALL CHOC/VA", 505f to 580f to "$ 3.890"),
            listOf(180f to 440f to "7803908000843 BARRA DE FRU", 505f to 580f to "$ 4.790"),
            listOf(180f to 440f to "7801220003276 CROQ PAPAS", 505f to 580f to "$ 2.850"),
            listOf(180f to 440f to "7802930005710 MANT 200GR", 505f to 580f to "$ 2.850"),
            listOf(180f to 350f to "CODIGO: 7802910007345"),
            listOf(180f to 490f to "8X750 YOG PROTEIN ARANDA$", 520f to 580f to "6.000"),
            listOf(180f to 350f to "CODIGO: 7802900001407"),
            listOf(180f to 490f to "4X690 YOG PROT FRUTILLA$", 520f to 580f to "2.760"),
            listOf(180f to 340f to "RF Lleve N x $", 530f to 580f to "-370"),
            listOf(180f to 440f to "7613287833525 FITNESS M/A", 505f to 580f to "$ 3.490"),
            listOf(180f to 440f to "7806500241232 SE NOVA 300", 505f to 580f to "$ 2.290"),
            listOf(180f to 360f to "RF Precio Antes Ahora", 530f to 580f to "-300"),
            listOf(180f to 350f to "CODIGO: 7802575755575"),
            listOf(180f to 460f to "3X1.090 ARROZ CHAUFAN", 505f to 580f to "$ 3.270"),
            listOf(180f to 350f to "CODIGO: 7802800576715"),
            listOf(180f to 470f to "6X280 REFRESCO MANGO", 505f to 580f to "$ 1.680"),
            listOf(180f to 340f to "RF Lleve N x $", 530f to 580f to "-546"),
            listOf(180f to 350f to "CODIGO: 7802800576746"),
            listOf(180f to 495f to "6X280 REFRESCO MELON TUN$", 520f to 580f to "1.680"),
            listOf(180f to 340f to "RF Lleve N x $", 530f to 580f to "-364"),
            listOf(180f to 440f to "8858463003456 ATUN LOMITO", 505f to 580f to "$ 1.350"),
            listOf(180f to 350f to "CODIGO: 7802910009691"),
            listOf(180f to 495f to "6X550 LECHE PROTEIN CAPP$", 520f to 580f to "3.300"),
            listOf(180f to 440f to "0021000026982 M LIGHT 449", 505f to 580f to "$ 4.890"),
            listOf(180f to 440f to "7809611 721 150 ROLL SALMON", 505f to 580f to "$ 2.890"),
            listOf(180f to 440f to "8001665710275 RAV CALYCEB", 505f to 580f to "$ 4.690"),
            listOf(340f to 430f to "SUBTOTAL", 510f to 580f to "51.090"),
            listOf(360f to 450f to "TOTAL", 510f to 580f to "51.090"),
            listOf(180f to 330f to "MI CLUB $ 413")
        )

        val segments = mutableListOf<OcrTextSegment>()
        rowSpecs.forEachIndexed { idx, cols ->
            val y = 100f + idx * 18f
            cols.forEach { (range, text) ->
                segments.add(rotateSegment(text, range.first, range.second, y, 14f, 9.55f))
            }
        }

        val skewDeg = ReceiptGeometryRowReconstructor.estimateSkewDegrees(segments)
        assertTrue("Expected skew ~9.55 deg, got $skewDeg", skewDeg in 8.5f..10.5f)

        val reconstructed = ReceiptGeometryRowReconstructor.reconstructLines(segments)
        val parsed = LiderReceiptOcrParser.parse(reconstructed)

        assertEquals("001339960426", parsed.folioNumber)
        assertEquals("13/11/2026", parsed.dateText)
        assertEquals(16, parsed.items.size)
        assertEquals(43, parsed.items.sumOf { it.quantity })
        assertEquals(51090, parsed.items.sumOf { it.subtotalClp - it.discountClp })
        assertEquals(51090, parsed.detectedTotalClp)
        assertEquals("7809611721150", parsed.items[14].barcodeEan)
        assertEquals("ROLL SALMON", parsed.items[14].description)
    }

    @Test
    fun handlesOcrTyposAndSmudges() {
        val raw = """
            SUC: AV. DIEZ DE JULIO #1825
            3ol. Electronica: 001339960426 Caja: 0087
            Fecha: 13/11/2026 Hora: 12:53:47
            7801220003276 CROQ PAPAS $ 2 850
            CODIGO: 7802910007345
            8750 YOG PROTEIN ARANDA$ 6.000
            CODIGO: 7802575755575
            3X1.090 ARROZ CHAUFAN RSy ¢ o a]
            CODIGO: 7802800576715
            6X280 REFRESCO MANGO $ l.680
            RF Lleve N x $ -546
            SUBTOTAL 13.264
            MI CLUB $ 413
            TOTAL $ 13.264
        """.trimIndent()

        val parsed = LiderReceiptOcrParser.parse(raw)
        assertEquals("001339960426", parsed.folioNumber)
        assertEquals(4, parsed.items.size)
        assertEquals(2850, parsed.items[0].subtotalClp)
        assertEquals(8, parsed.items[1].quantity)
        assertEquals(750, parsed.items[1].unitPriceClp)
        assertEquals(6000, parsed.items[1].subtotalClp)
        assertEquals(3, parsed.items[2].quantity)
        assertEquals(1090, parsed.items[2].unitPriceClp)
        assertEquals(3270, parsed.items[2].subtotalClp)
        assertEquals(1680, parsed.items[3].subtotalClp)
        assertEquals(546, parsed.items[3].discountClp)
        assertEquals(13264, parsed.detectedTotalClp)
    }

    @Test
    fun doesNotThrowIllegalGroupReferenceOnCentSectionOrDollarPunctuation() {
        val raw = """
            Bol. Electronica: 001311396678 Caja: 0086
            Fecha: 19/11/2026 Hora: 17:58:39
            0078742259864 GALLETA LIMO ¢ 3.890
            CODIGO: 7802900001407
            4X690 YOG PROT FRUTILLA$: 2.760
            RF Lleve N x $ § -370
            CODIGO: 7802800576746
            6X280 REFRESCO MELON TUN$. 1.680
            7801220003276 CROQ PAPAS $; 2.850
            TOTAL $ 10.810
        """.trimIndent()

        val parsed = LiderReceiptOcrParser.parse(raw)
        assertEquals("001311396678", parsed.folioNumber)
        assertEquals("19/11/2026", parsed.dateText)
        assertEquals(4, parsed.items.size)
        assertEquals(3890, parsed.items[0].subtotalClp)
        assertEquals(2760, parsed.items[1].subtotalClp)
        assertEquals(370, parsed.items[1].discountClp)
        assertEquals(1680, parsed.items[2].subtotalClp)
        assertEquals(2850, parsed.items[3].subtotalClp)
        assertEquals(10810, parsed.detectedTotalClp)
    }

    @Test
    fun parsesSecondUploaded16Item50UnitLiderReceipt() {
        val raw = """
            SUC: AV. DIEZ DE JULIO #1625
            SANTIAGO - REG.METROPOLITANA
            RUT: 76.134.946-5
            Bol. Electronica: 001311396678 Caja: 0086
            Fecha: 19/11/2026 Hora: 17:58:39
            0078742259864 GALLETA LIMO $ 3.890
            7803520003109 COOKIE DIET $ 3.290
            7801909002750 LOM PV 450G $ 5.590
            7613287833525 FITNESS M/A $ 3.490
            CODIGO: 7801220003276
            2X2.850 CROQUETAS DE PAPAS$ 5.700
            CODIGO: 7802910007345
            8X75C YOG PROTEIN ARANDA$ 6.000
            CODIGO: 7802900001407
            4X690 YOG PROT FRUTILLA$ 2.760
            RF Lleve N x $ -370
            CODIGO: 7802900002039
            4X690 PROTEIN VAIN $ 2.760
            RF Lleve N x $ -370
            7806500496922 TP NOVA 100M $ 3.590
            7809611721198 NUGG SALMON $ 2.550
            CODIGO: 7802800576715
            10X280 REFRESCO MANGO $ 2.800
            RF Lleve N x $ -820
            CODIGO: 7802800576746
            6X280 REFRESCO MELON TUN$ 1.680
            RF Lleve N x $ -410
            CODIGO: 8858463003456
            2X1.350 ATUN LOMITO AG 160$ 2.700
            CODIGO: 7802910009691
            6X550 LECHE PROTEIN CAPP$ 3.300
            7802410004936 PALTA CILA $ 2.690
            RF Precio Antes Ahora -700
            8001665700115 TON PASTA HU $ 4.550
            SUBTOTAL 54.670
            TOTAL $ 54.670
            TOTAL NUMERO DE ARTIC VEND = 50
        """.trimIndent()

        val parsed = LiderReceiptOcrParser.parse(raw)
        assertEquals("001311396678", parsed.folioNumber)
        assertEquals("19/11/2026", parsed.dateText)
        assertEquals(16, parsed.items.size)
        assertEquals(50, parsed.items.sumOf { it.quantity })
        val yog = parsed.items[5]
        assertEquals(8, yog.quantity)
        assertEquals(750, yog.unitPriceClp)
        assertEquals(6000, yog.subtotalClp)
        val atun = parsed.items[12]
        assertEquals(2, atun.quantity)
        assertEquals(1350, atun.unitPriceClp)
        assertEquals(2700, atun.subtotalClp)
        assertEquals(54670, parsed.items.sumOf { it.subtotalClp - it.discountClp })
        assertEquals(54670, parsed.detectedTotalClp)
    }

    @Test
    fun filtersReceiptsToPastFourWeeksAndNormalizesDates() {
        val today = LocalDate.of(2026, 11, 26)

        assertEquals(LocalDate.of(2026, 11, 19), ReceiptDateUtils.parseReceiptDate("19/11/2026"))
        assertEquals("19/11/2026", ReceiptDateUtils.normalizeDateText("2026-11-19"))
        assertEquals("19/11/2026", ReceiptDateUtils.normalizeDateText("19.11.26 17:58"))
        assertNull(ReceiptDateUtils.parseReceiptDate(""))
        assertNull(ReceiptDateUtils.parseReceiptDate("31/02/2026"))

        assertTrue(ReceiptDateUtils.isWithinPastFourWeeks("19/11/2026", today))
        assertTrue(ReceiptDateUtils.isWithinPastFourWeeks("13/11/2026", today))
        assertTrue(ReceiptDateUtils.isWithinPastFourWeeks("29/10/2026", today)) // exactamente 28 días
        assertFalse(ReceiptDateUtils.isWithinPastFourWeeks("28/10/2026", today)) // 29 días
        assertFalse(ReceiptDateUtils.isWithinPastFourWeeks("", today))
        assertFalse(ReceiptDateUtils.isWithinPastFourWeeks("   ", today))
    }

    @Test
    fun parsesConditionalMultiBuyShelfTagsAndCalculatesBundlePlusRemainderTotals() {
        val yogurtTag = """
            Precio Rebajado
            4x$2.390
            pagando con todo medio de pago
            P. unitario: $ 690 Ahorro: $370
            YOG PROT+ FRUTILLA 155GR
            SOPROLE
            $3.855 x KG
            Vigencia: del 9 de octubre al 6 de enero
            * 7 8 0 2 9 0 0 0 0 1 4 0 7 *
            Destacado: LISTA 4 2026 EXP- P.REBAJADO Item: 646532
            Categoria: 8424 - YOGURT
        """.trimIndent()

        val parsedYogurt = LiderShelfTagOcrParser.parse(yogurtTag)
        assertEquals("YOG PROT+ FRUTILLA 155GR", parsedYogurt.productName)
        assertEquals("SOPROLE", parsedYogurt.brand)
        assertEquals(690, parsedYogurt.currentPriceClp)
        assertEquals(690, parsedYogurt.normalPriceClp)
        assertEquals(4, parsedYogurt.promoMinQty)
        assertEquals(2390, parsedYogurt.promoBundlePriceClp)
        assertEquals(370, parsedYogurt.savingsClp)
        assertEquals("7802900001407", parsedYogurt.barcodeOrSku)
        assertTrue(parsedYogurt.isOffer)

        assertEquals(2070, PriceCalculationUtils.calculateLineTotalClp(3, 690, 4, 2390))
        assertEquals(2390, PriceCalculationUtils.calculateLineTotalClp(4, 690, 4, 2390))
        assertEquals(3080, PriceCalculationUtils.calculateLineTotalClp(5, 690, 4, 2390))
        assertEquals(4780, PriceCalculationUtils.calculateLineTotalClp(8, 690, 4, 2390))

        val liveanTag = """
            Precio Rebajado
            10x$1.890
            pagando con todo medio de pago
            P. unitario: $ 280 Ahorro: $910
            REFRESCO PERA DE AGU 7GR
            LIVEAN
            $27.000 x KG
            Vigencia: del 9 de octubre al 6 de enero
            * 7 8 0 2 8 0 0 5 7 6 4 9 2 *
            Destacado: LISTA 4 2026 EXP- P.REBAJADO Item: 286804
            Categoria: 8468 - BEBIDAS DILUIBLES
        """.trimIndent()

        val parsedLivean = LiderShelfTagOcrParser.parse(liveanTag)
        assertEquals("REFRESCO PERA DE AGU 7GR", parsedLivean.productName)
        assertEquals(280, parsedLivean.currentPriceClp)
        assertEquals(10, parsedLivean.promoMinQty)
        assertEquals(1890, parsedLivean.promoBundlePriceClp)
        assertEquals(910, parsedLivean.savingsClp)
        assertEquals("7802800576492", parsedLivean.barcodeOrSku)

        assertEquals(1890, PriceCalculationUtils.calculateLineTotalClp(10, 280, 10, 1890))
        assertEquals(2450, PriceCalculationUtils.calculateLineTotalClp(12, 280, 10, 1890))
    }

    @Test
    fun supportsMultiItemRequestsAndSevenDayBoughtExpiry() {
        val now = 1_800_000_000_000L
        val sixDaysMs = 6L * 24L * 60L * 60L * 1000L
        val eightDaysMs = 8L * 24L * 60L * 60L * 1000L
        val items = listOf(
            RequestedShoppingItem("Yogurt Proteína", 4),
            RequestedShoppingItem("Refresco Pera", 10)
        )
        val req = PurchaseRequestEntity(
            requestId = 100L,
            requesterUserId = "user_1",
            requesterName = "Cinder",
            requestedItemName = "4x Yogurt Proteína, 10x Refresco Pera",
            quantity = 14,
            status = RequestStatus.COMPRADA,
            itemsJson = RequestItemsCodec.encode(items),
            boughtAtMillis = now - sixDaysMs,
            updatedAtMillis = now - sixDaysMs
        )

        assertEquals(2, req.parsedItems().size)
        assertEquals("Yogurt Proteína", req.parsedItems()[0].name)
        assertEquals(10, req.parsedItems()[1].quantity)
        assertFalse(req.isExpired(now))

        val expiredBought = req.copy(boughtAtMillis = now - eightDaysMs, updatedAtMillis = now - eightDaysMs)
        assertTrue(expiredBought.isExpired(now))

        val oldPending = req.copy(
            status = RequestStatus.PENDIENTE,
            boughtAtMillis = null,
            updatedAtMillis = now - (15L * 24L * 60L * 60L * 1000L)
        )
        assertFalse(oldPending.isExpired(now))
    }

    @Test
    fun formatsStockQuantitiesCleanly() {
        assertEquals("6", formatStockQuantity(6.0))
        assertEquals("1.5", formatStockQuantity(1.5))
        assertEquals("0", formatStockQuantity(0.0))
        assertEquals("0", formatStockQuantity(-2.0))
    }

    @Test
    fun derivesRegularRebateAndMultiBuyPriceHistoryFromParsedReceiptItems() {
        val raw = """
            Bol. Electronica: 001311396678
            Fecha: 19/11/2026
            CODIGO: 7802910007345
            8X75C YOG PROTEIN ARANDA$ 6.000
            CODIGO: 7802900001407
            4X690 YOG PROT FRUTILLA$ 2.760
            RF Lleve N x $ -370
            7802410004936 PALTA CILA $ 2.690
            RF Precio Antes Ahora -700
            TOTAL $ 10.380
        """.trimIndent()

        val parsed = LiderReceiptOcrParser.parse(raw)
        assertEquals(3, parsed.items.size)

        val regular = PriceCalculationUtils.derivePriceHistoryFromReceiptItem(
            parsed.items[0].quantity,
            parsed.items[0].unitPriceClp,
            parsed.items[0].discountClp,
            parsed.items[0].discountLabel
        )!!
        assertEquals(750, regular.capturedPriceClp)
        assertNull(regular.normalPriceClp)
        assertNull(regular.promoMinQty)
        assertFalse(regular.isOffer)

        val multiBuy = PriceCalculationUtils.derivePriceHistoryFromReceiptItem(
            parsed.items[1].quantity,
            parsed.items[1].unitPriceClp,
            parsed.items[1].discountClp,
            parsed.items[1].discountLabel
        )!!
        assertEquals(690, multiBuy.capturedPriceClp)
        assertEquals(690, multiBuy.normalPriceClp)
        assertEquals(4, multiBuy.promoMinQty)
        assertEquals(2390, multiBuy.promoBundlePriceClp)
        assertEquals(370, multiBuy.savingsClp)
        assertTrue(multiBuy.isOffer)

        val unitRebate = PriceCalculationUtils.derivePriceHistoryFromReceiptItem(
            parsed.items[2].quantity,
            parsed.items[2].unitPriceClp,
            parsed.items[2].discountClp,
            parsed.items[2].discountLabel
        )!!
        assertEquals(1990, unitRebate.capturedPriceClp)
        assertEquals(2690, unitRebate.normalPriceClp)
        assertNull(unitRebate.promoMinQty)
        assertNull(unitRebate.promoBundlePriceClp)
        assertEquals(700, unitRebate.savingsClp)
        assertTrue(unitRebate.isOffer)
    }

    @Test
    fun notifiesOtherHouseholdMembersOnlyForActiveEveryoneRequests() {
        val items = listOf(
            RequestedShoppingItem("Leche", 2),
            RequestedShoppingItem("Pan", 1)
        )
        val everyoneReq = PurchaseRequestEntity(
            requestId = 200L,
            requesterUserId = "user_2",
            requesterName = "Familiar",
            requestedItemName = "2x Leche, 1x Pan",
            quantity = 3,
            status = RequestStatus.PENDIENTE,
            targetScope = RequestScope.EVERYONE,
            itemsJson = RequestItemsCodec.encode(items)
        )

        assertEquals("2x Leche, 1x Pan", everyoneReq.itemsSummaryText())
        assertTrue(everyoneReq.shouldNotifyHouseholdMember("user_admin"))
        assertFalse(everyoneReq.shouldNotifyHouseholdMember("user_2"))

        val selfOnlyReq = everyoneReq.copy(targetScope = RequestScope.SELF)
        assertFalse(selfOnlyReq.shouldNotifyHouseholdMember("user_admin"))

        val boughtReq = everyoneReq.copy(status = RequestStatus.COMPRADA)
        assertFalse(boughtReq.shouldNotifyHouseholdMember("user_admin"))

        val deletedReq = everyoneReq.copy(isDeleted = true)
        assertFalse(deletedReq.shouldNotifyHouseholdMember("user_admin"))
    }
}
