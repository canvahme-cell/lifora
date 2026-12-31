package com.lifora.core.model.finance

/** A money movement read from a bKash / Nagad / Rocket / bank notification or SMS. */
data class MoneyMessage(
    val provider: AccountType,
    val incoming: Boolean,
    val amountMinor: Long,
    val feeMinor: Long = 0,
    val counterparty: String = "",
    val reference: String = "",
    val kind: String = "",
)

/** Reads the usual Bangladeshi mobile-money and bank messages. Unknown text gives null (nothing is guessed). */
object MoneyMessages {
    private val BN = "০১২৩৪৫৬৭৮৯"
    private fun latin(s: String) = s.map { c -> BN.indexOf(c).takeIf { it >= 0 }?.let { '0' + it } ?: c }.joinToString("")

    private val amountRe = Regex("""(?:tk\.?|bdt|৳|taka|টাকা)\s*:?\s*([\d,]+(?:\.\d{1,2})?)|([\d,]+(?:\.\d{1,2})?)\s*(?:tk|taka|bdt|টাকা)""", RegexOption.IGNORE_CASE)
    private val feeRe = Regex("""(?:fee|charge|চার্জ)\s*:?\s*(?:tk\.?|bdt|৳)?\s*([\d,]+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
    /** The number the provider gives a transaction, whole ("2026120808-2-1181810"): by it the same one is known again. */
    private val idRe = Regex("""(?:trxid|txnid|trx id|txn id|tr id|transaction id)\s*[:.]?\s*([A-Z0-9][A-Z0-9-]{4,}[A-Z0-9])""", RegexOption.IGNORE_CASE)
    // A bank's own number. With a wallet, "Ref" is what the sender typed ("RENT2026"), which comes back every month.
    private val bankRefRe = Regex("""\bref(?:erence)?(?: no)?\s*[:.]?\s*((?=[A-Z-]*\d)[A-Z0-9][A-Z0-9-]{4,}[A-Z0-9])""", RegexOption.IGNORE_CASE)
    private val OUT_KINDS = listOf("cash out", "send money", "payment", "recharge", "debited")
    // Money that came in is named as such first: a message about it may also speak of "Add Money" or "Cash In".
    private val IN_KINDS = listOf("received", "cash in", "add money", "credited")
    // A standalone BD mobile number. The digit boundaries stop it matching a 10-digit run inside a long account or Tr Id.
    private val phoneRe = Regex("""(?<!\d)(?:\+?88)?0?1[3-9]\d{8}(?!\d)""")
    // A labelled amount with no currency word, e.g. CellFin's "Amount: 6000.00". Used only when no Tk-tagged amount is found.
    private val labeledAmountRe = Regex("""\bamount\s*:?\s*(?:tk\.?|bdt|৳)?\s*([\d,]+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)

    private fun minor(s: String): Long {
        val clean = s.replace(",", "")
        val parts = clean.split('.')
        return (parts[0].toLongOrNull() ?: 0) * 100 + (parts.getOrNull(1)?.padEnd(2, '0')?.take(2)?.toLongOrNull() ?: 0)
    }

    fun provider(source: String, text: String): AccountType? {
        val s = (source + " " + text).lowercase()
        val bankStatement = Regex("""a/c|acct|account|card""").containsMatchIn(s) &&
            ("debited" in s || "credited" in s || "withdrawn" in s || "deposited" in s)
        return when {
            // A bank-account statement wins even when it names a wallet as the other side
            // ("BDT 500 debited from your A/C ... and credited to bKash wallet ..."): the money moved in the bank account.
            bankStatement -> AccountType.BANK
            "bkash" in s || "বিকাশ" in s -> AccountType.BKASH
            "nagad" in s || "নগদ" in s -> AccountType.NAGAD
            "rocket" in s || ("dbbl" in s && "mobile" in s) -> AccountType.ROCKET
            // Copied SMS often lack the brand (it is only the sender): bKash writes "TrxID", Nagad "TxnID".
            Regex("""\btrx\s?id\b""").containsMatchIn(s) && ("tk" in s || "৳" in s) -> AccountType.BKASH
            Regex("""\btxn\s?id\b""").containsMatchIn(s) && ("tk" in s || "৳" in s) && !Regex("""a/c|acct|card""").containsMatchIn(s) -> AccountType.NAGAD
            // Bank app receipts (CellFin NPSB, PI Banking fund transfer) that name no mobile-money brand.
            "npsb" in s || "cellfin" in s || "fund transfer" in s || "pi banking" in s -> AccountType.BANK
            // A screen or notification too terse to tell from its text: fall back to the app's package.
            else -> MoneyApps.PACKAGES[source]
        }
    }

    /** [source] is the app package or SMS sender; [text] the notification title + text. */
    fun parse(source: String, text: String): MoneyMessage? {
        val t = latin(text)
        val p = provider(source, t) ?: return null
        val low = t.lowercase()
        // A bank P2P SMS often names both sides ("debited from your a/c ... and credited to <recipient>"): the side tied
        // to "your" account decides the direction, so check it before the generic word lists below.
        val yourDebit = ("debited" in low || "withdrawn" in low) && ("from your" in low || "from a/c" in low)
        val yourCredit = ("credited" in low || "deposited" in low) && ("to your" in low || "to a/c" in low)
        val incoming = when {
            yourDebit -> false
            yourCredit -> true
            listOf("received", "credited", "deposited", "cash in", "add money", "refund", "জমা", "পেয়েছেন", "গ্রহণ").any { it in low } -> true
            listOf("send money", "sent", "cash out", "payment", "paid", "debited", "withdrawn", "recharge", "purchase", "transfer to", "npsb transfer", "fund transfer", "পাঠিয়েছেন", "ক্যাশ আউট", "পেমেন্ট").any { it in low } -> false
            else -> return null
        }
        if ("otp" in low || "verification code" in low || "pin" in low && "amount" !in low && "tk" !in low) return null
        val fee = feeRe.find(t)?.groupValues?.get(1)?.let(::minor) ?: 0
        // The first amount that is not the fee or the balance.
        val amounts = amountRe.findAll(t).filterNot { m ->
            val before = t.substring(maxOf(0, m.range.first - 12), m.range.first).lowercase()
            "balance" in before || "fee" in before || "charge" in before || "ব্যালেন্স" in before
        }.mapNotNull { m -> (m.groupValues[1].ifEmpty { m.groupValues[2] }).takeIf { it.isNotEmpty() }?.let(::minor) }.filter { it > 0 }.toList()
        val amount = amounts.firstOrNull()
            ?: labeledAmountRe.find(t)?.groupValues?.get(1)?.let(::minor)?.takeIf { it > 0 }
            ?: return null
        val kind = (if (incoming) IN_KINDS else OUT_KINDS).firstOrNull { it in low }.orEmpty()
        val id = idRe.find(t) ?: if (p == AccountType.BANK) bankRefRe.find(t) else null
        return MoneyMessage(p, incoming, amount, fee, phoneRe.find(t)?.value.orEmpty(), id?.groupValues?.get(1).orEmpty(), kind)
    }
}
