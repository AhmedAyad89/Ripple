package app.ripple.claude

import app.ripple.data.TokenUse

/** Dollars for a million tokens, which is also millionths of a dollar for one. As listed in December 2026. */
private class Price(val input: Double, val cacheRead: Double, val cacheWrite: Double, val output: Double)

private val Opus55 = Price(input = 4.0, cacheRead = 0.2, cacheWrite = 5.0, output = 20.0)

/** Opus 5 and earlier, which a declined request may be passed on to. */
private val OlderOpus = Price(input = 5.0, cacheRead = 0.5, cacheWrite = 6.25, output = 25.0)

/** One search of the web, whatever came of it. What it found is paid for as input. */
internal const val SEARCH_MICRO_DOLLARS = 10_000L

/** What a request cost, in millionths of a dollar. A model with no price here counts as the dearer one. */
internal fun costMicroDollars(model: String, tokens: TokenUse): Long {
    val price = if (model.startsWith("claude-opus-5-5")) Opus55 else OlderOpus
    return with(tokens) {
        input * price.input + cacheRead * price.cacheRead + cacheWrite * price.cacheWrite + output * price.output
    }.toLong()
}
