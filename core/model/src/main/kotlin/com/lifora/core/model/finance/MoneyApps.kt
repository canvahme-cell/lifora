package com.lifora.core.model.finance

/**
 * Bangladeshi bank and mobile-money apps whose success screens and notifications Lifora may read. The package decides
 * which app is in front (screen capture) or which app posted a notification; it is also a privacy guard, since only
 * these apps are ever read. It is NOT needed for the SMS path, which recognises any bank's message by its text.
 *
 * Package names were taken from each app's Google Play listing where possible; an unknown or renamed one simply never
 * triggers (the SMS path still covers that bank). The provider is only a fallback used when a screen or notification is
 * too terse for [MoneyMessages.parse] to tell from the text; richer text always wins.
 */
object MoneyApps {
    val PACKAGES: Map<String, AccountType> = mapOf(
        // Mobile financial services
        "com.bKash.customerapp" to AccountType.BKASH, // bKash
        "com.konasl.nagad" to AccountType.NAGAD, // Nagad
        "com.dbbl.mbs.apps.main" to AccountType.ROCKET, // Rocket (Dutch-Bangla MFS)
        "com.dbbl.nexus.pay" to AccountType.BANK, // NexusPay (Dutch-Bangla)
        // Bank apps
        "com.ibbl.cellfin" to AccountType.BANK, // CellFin (Islami Bank)
        "com.ionicframework.icellular894076" to AccountType.BANK, // IBBL iSmart (Islami Bank)
        "com.pubali.internet.banking" to AccountType.BANK, // PI Banking (Pubali Bank)
        "com.ebl.skybanking" to AccountType.BANK, // EBL Skybanking (Eastern Bank)
        "com.bracbank.astha" to AccountType.BANK, // Astha (BRAC Bank)
        "com.thecitybank.citytouch" to AccountType.BANK, // Citytouch (City Bank)
        "bd.com.ucb.unet" to AccountType.BANK, // UCB One / Unet (United Commercial Bank)
        "bd.com.sonalibank.sw" to AccountType.BANK, // Sonali e-Wallet (Sonali Bank)
    )

    /**
     * The phone companies' own apps, where recharges and packs are bought. They hold no money of the user's: what was paid
     * with is read from the text, and asked when it is not said. Airtel's name could not be checked; Teletalk's and Skitto's
     * are not known, so those are read from their SMS and the wallet's message.
     */
    val OPERATORS: Map<String, String> = mapOf(
        "com.portonics.mygp" to "Grameenphone", // MyGP
        "com.arena.banglalinkmela.app" to "Banglalink", // MyBL
        "net.omobio.robisc" to "Robi", // My Robi
        "net.omobio.airtelsc" to "Airtel", // My Airtel
    )

    /** Packages whose screens/notifications may be read. */
    val PACKAGE_NAMES: Set<String> = PACKAGES.keys + OPERATORS.keys
}
