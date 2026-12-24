package app.khairiyat.data

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale

/** A country and its calling code, for typing numbers as "+92" and "3001234567". */
data class Country(val iso: String, val code: String) {
    val name: String get() = Locale("", iso).displayCountry
    /** The flag, from the two letters. */
    val flag: String get() = iso.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}

object Countries {
    // ISO code and calling code. Countries sharing +1 or +7 are listed under the same code.
    private const val TABLE =
        "AF93 AL355 DZ213 AS1 AD376 AO244 AI1 AG1 AR54 AM374 AW297 AU61 AT43 AZ994 BS1 BH973 BD880 BB1 BY375 BE32 " +
        "BZ501 BJ229 BM1 BT975 BO591 BA387 BW267 BR55 BN673 BG359 BF226 BI257 KH855 CM237 CA1 CV238 KY1 CF236 TD235 " +
        "CL56 CN86 CO57 KM269 CG242 CD243 CR506 CI225 HR385 CU53 CY357 CZ420 DK45 DJ253 DM1 DO1 EC593 EG20 SV503 " +
        "GQ240 ER291 EE372 SZ268 ET251 FJ679 FI358 FR33 GF594 PF689 GA241 GM220 GE995 DE49 GH233 GI350 GR30 GL299 " +
        "GD1 GP590 GU1 GT502 GN224 GW245 GY592 HT509 HN504 HK852 HU36 IS354 IN91 ID62 IR98 IQ964 IE353 IL972 IT39 " +
        "JM1 JP81 JO962 KZ7 KE254 KI686 KW965 KG996 LA856 LV371 LB961 LS266 LR231 LY218 LI423 LT370 LU352 MO853 " +
        "MG261 MW265 MY60 MV960 ML223 MT356 MH692 MQ596 MR222 MU230 MX52 FM691 MD373 MC377 MN976 ME382 MS1 MA212 " +
        "MZ258 MM95 NA264 NR674 NP977 NL31 NC687 NZ64 NI505 NE227 NG234 KP850 MK389 NO47 OM968 PK92 PW680 PS970 " +
        "PA507 PG675 PY595 PE51 PH63 PL48 PT351 PR1 QA974 RE262 RO40 RU7 RW250 KN1 LC1 VC1 WS685 SM378 ST239 SA966 " +
        "SN221 RS381 SC248 SL232 SG65 SK421 SI386 SB677 SO252 ZA27 KR82 SS211 ES34 LK94 SD249 SR597 SE46 CH41 SY963 " +
        "TW886 TJ992 TZ255 TH66 TL670 TG228 TO676 TT1 TN216 TR90 TM993 TC1 TV688 UG256 UA380 AE971 GB44 US1 UY598 " +
        "UZ998 VU678 VA39 VE58 VN84 VG1 VI1 YE967 ZM260 ZW263"

    val all: List<Country> by lazy {
        TABLE.split(' ').map { Country(it.take(2), it.drop(2)) }.sortedBy { it.name }
    }

    fun byIso(iso: String?): Country? = iso?.uppercase()?.let { i -> all.firstOrNull { it.iso == i } }

    /** This phone's own country: the SIM's, else the network's, else the language setting's, else Pakistan. */
    fun home(c: Context): Country {
        val tm = c.getSystemService(TelephonyManager::class.java)
        return listOf(tm?.simCountryIso, tm?.networkCountryIso, Locale.getDefault().country)
            .firstNotNullOfOrNull { byIso(it?.takeIf(String::isNotBlank)) } ?: byIso("PK")!!
    }

    /** Splits "+923001234567" into its country and the rest. Prefers [home] when a code is shared (+1, +7). */
    fun split(full: String, home: Country): Pair<Country, String>? {
        if (!full.startsWith("+")) return null
        val d = full.drop(1)
        if (d.startsWith(home.code)) return home to d.drop(home.code.length)
        val c = all.filter { d.startsWith(it.code) }.maxByOrNull { it.code.length } ?: return null
        return c to d.drop(c.code.length)
    }
}
