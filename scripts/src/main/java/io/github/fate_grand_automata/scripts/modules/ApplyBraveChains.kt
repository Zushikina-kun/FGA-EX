package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.enums.BraveChainEnum
import io.github.fate_grand_automata.scripts.enums.CardTypeEnum
import io.github.fate_grand_automata.scripts.models.NPUsage
import io.github.fate_grand_automata.scripts.models.ParsedCard
import io.github.fate_grand_automata.scripts.models.toFieldSlot
import java.util.Collections

/**
 * The default card picker, used when Chain Priority is off and as Chain Priority's fallback.
 *
 * The only addition over the original upstream code is [BraveChainEnum.Always], which every `when`
 * over the enum has to handle and which is treated exactly like [BraveChainEnum.WithNP].
 * Stunned-card fixes for [withNp] have been applied here; the remaining known issue in [avoid]
 * is documented as a TODO comment. Chain Priority's own fixes live in its handlers under `modules/attack`.
 */
object ApplyBraveChains {
    private fun rearrange(cards: List<ParsedCard>, rearrange: Boolean, npUsage: NPUsage): List<ParsedCard> {
        if (rearrange &&
            // If there are cards before NP, at max there's only 1 card after NP
            npUsage.cardsBeforeNP == 0 &&
            // If there are more than 1 NPs, only 1 card after NPs at max
            npUsage.nps.size <= 1
        ) {
            val cardsToRearrange = List(cards.size) { index -> index }
                .take((3 - npUsage.nps.size).coerceAtLeast(0))
                .reversed()

            // When clicking 3 cards, move the card with 2nd highest priority to last position to amplify its effect
            // Do the same when clicking 2 cards unless they're used before NPs.
            if (cardsToRearrange.size in 2..3) {
                return cards.toMutableList().also {
                    Collections.swap(it, cardsToRearrange[1], cardsToRearrange[0])
                }
            }
        }

        return cards
    }

    private fun withNp(cards: List<ParsedCard>, rearrange: Boolean, npUsage: NPUsage): List<ParsedCard> {
        val justRearranged by lazy {
            rearrange(
                cards = cards.take(3),
                rearrange = rearrange,
                npUsage = npUsage,
            )
        }

        val firstNp = npUsage.nps.firstOrNull() ?: return justRearranged
        val fieldSlot = firstNp.toFieldSlot()

        // Keep only the NP owner's playable (non-stunned) cards at the front; push their stunned
        // cards behind the non-matching cards so they never displace playable faces from other Servants.
        val matchingPlayable = cards.filter { it.fieldSlot == fieldSlot && !it.isStunned }
        val matchingStunned = cards.filter { it.fieldSlot == fieldSlot && it.isStunned }
        val nonMatchingCards = cards - matchingPlayable - matchingStunned
        val combinedCards = (matchingPlayable + nonMatchingCards + matchingStunned).toMutableList()
        /*
          When rearrange is active and there is 1 NP and 1 Card before NP,
          we want the best or matching face-card after NP.
         */
        if (rearrange &&
            listOf(npUsage.nps.size, npUsage.cardsBeforeNP).all { it == 1 }
        ) {
            // Guard: need at least two cards to swap, and skip the swap when the second card is
            // stunned (swapping it to position 0 would place it immediately before the NP).
            if (combinedCards.size >= 2 && !combinedCards[1].isStunned) {
                Collections.swap(combinedCards, 0, 1)
            }
        }

        return rearrange(
            cards = combinedCards,
            rearrange = rearrange,
            npUsage = npUsage,
        )
    }

    private fun avoid(cards: List<ParsedCard>, rearrange: Boolean): List<ParsedCard> {
        // TODO: Both paths can pick stunned cards, and the rearranged path assumes three faces exist.
        // A safe fix requires separating playable and stunned faces before grouping, then appending
        // stunned faces at the end, and skipping the rearranged path when fewer than three playable
        // faces are available. This restructuring touches all branch return sites and needs
        // real-device verification to confirm stunned servants are detected reliably during avoid mode.
        val cardsGroupedByServant = cards.groupBy { it.servant }.values

        if (cardsGroupedByServant.size > 1) {
            if (rearrange) {
                // Top 3 priority cards grouped by servant
                val topGrouped = cards
                    .take(3)
                    .groupBy { it.servant }
                    .map { it.value }

                when (topGrouped.size) {
                    // All 3 cards of same servant
                    1 -> {
                        val group = cardsGroupedByServant.first { topGrouped[0][0] in it }

                        // Check if there's another servant
                        val otherCard = cards
                            .firstOrNull { it !in group }

                        // If there's no other servant, this will fallback to default card picker
                        if (otherCard != null) {
                            return listOf(
                                topGrouped[0][0],
                                otherCard,
                                topGrouped[0][1],
                            )
                        }
                    }

                    // Ideal case. 2 servant cards
                    2 -> {
                        // servant with 2 cards in first place
                        val topSorted = topGrouped
                            .sortedByDescending { it.size }

                        return listOf(
                            topSorted[0][0],
                            topSorted[1][0],
                            topSorted[0][1],
                        )
                    }

                    // Brave chain will already be avoided, but we can rearrange to optimize
                    3 -> {
                        return listOf(
                            topGrouped[0][0],
                            topGrouped[2][0],
                            topGrouped[1][0],
                        )
                    }
                }
            } else {
                return legacyAvoidBraveChains(cards, cardsGroupedByServant)
            }
        }

        return emptyList()
    }

    private fun legacyAvoidBraveChains(
        cards: List<ParsedCard>,
        cardsGroupedByServant: Collection<List<ParsedCard>>,
    ): List<ParsedCard> {
        val pickedCards = mutableListOf<ParsedCard>()
        val remainingCards = cards.toMutableList()
        var lastGroup = emptyList<ParsedCard>()

        while (true) {
            val otherServantCard = remainingCards.firstOrNull { it !in lastGroup } ?: break
            lastGroup = cardsGroupedByServant.firstOrNull { otherServantCard in it } ?: break

            pickedCards += otherServantCard
            remainingCards -= otherServantCard
        }

        return pickedCards
    }

    private fun braveFirst(cards: List<ParsedCard>, rearrange: Boolean, npUsage: NPUsage): List<ParsedCard> {
        // The top-priority servant is the owner of cards[0] (already sorted by FaceCardPriority).
        val topServant = cards.firstOrNull()?.servant
        if (topServant != null) {
            val servantCards = cards.filter { it.servant == topServant && !it.isStunned }
            if (servantCards.size >= 3) {
                val picked = rearrange(cards = servantCards.take(3), rearrange = rearrange, npUsage = npUsage)
                val notPicked = cards - picked
                return picked + notPicked
            }
        }
        // Top-priority servant cannot form a brave chain — fall through to WithNP behavior.
        return withNp(cards = cards, rearrange = rearrange, npUsage = npUsage)
            .let { picked ->
                val notPicked = cards - picked
                picked + notPicked
            }
    }

    private fun mightyFirst(cards: List<ParsedCard>, rearrange: Boolean, npUsage: NPUsage): List<ParsedCard> {
        val playable = cards.filter { !it.isStunned && it.type != CardTypeEnum.Unknown }
        val quickCard = playable.firstOrNull { it.type == CardTypeEnum.Quick }
        val artsCard = playable.firstOrNull { it.type == CardTypeEnum.Arts }
        val busterCard = playable.firstOrNull { it.type == CardTypeEnum.Buster }
        if (quickCard != null && artsCard != null && busterCard != null) {
            // Preserve relative priority order from the sorted input (highest-priority card first).
            val picked = rearrange(
                cards = listOf(quickCard, artsCard, busterCard).sortedBy { cards.indexOf(it) },
                rearrange = rearrange,
                npUsage = npUsage,
            )
            val notPicked = cards - picked
            return picked + notPicked
        }
        // Mighty chain not possible — fall through to WithNP behavior.
        return withNp(cards = cards, rearrange = rearrange, npUsage = npUsage)
            .let { picked ->
                val notPicked = cards - picked
                picked + notPicked
            }
    }

    private fun quickFirst(cards: List<ParsedCard>, rearrange: Boolean, npUsage: NPUsage): List<ParsedCard> {
        val quickCard = cards.firstOrNull { it.type == CardTypeEnum.Quick && !it.isStunned }
        if (quickCard != null) {
            val remaining = (cards - quickCard).take(2)
            val picked = rearrange(
                cards = listOf(quickCard) + remaining,
                rearrange = rearrange,
                npUsage = npUsage,
            )
            val notPicked = cards - picked
            return picked + notPicked
        }
        // No Quick card — fall through to None (rearrange) behavior.
        return rearrange(cards = cards.take(3), rearrange = rearrange, npUsage = npUsage)
            .let { picked -> picked + (cards - picked) }
    }

    fun pick(
        cards: List<ParsedCard>,
        braveChains: BraveChainEnum,
        rearrange: Boolean = false,
        npUsage: NPUsage = NPUsage.none,
    ): List<ParsedCard> {
        val picked = when (braveChains) {
            BraveChainEnum.None -> rearrange(
                cards = cards.take(3),
                rearrange = rearrange,
                npUsage = npUsage,
            )

            BraveChainEnum.Always,
            BraveChainEnum.WithNP,
            -> withNp(
                cards = cards,
                rearrange = rearrange,
                npUsage = npUsage,
            )

            BraveChainEnum.Avoid -> avoid(
                cards = cards,
                rearrange = rearrange,
            )

            BraveChainEnum.BraveChainPriority -> return braveFirst(cards, rearrange, npUsage)

            BraveChainEnum.MightyChainPriority -> return mightyFirst(cards, rearrange, npUsage)

            BraveChainEnum.QuickFirst -> return quickFirst(cards, rearrange, npUsage)
        }

        val notPicked = cards - picked

        return picked + notPicked
    }
}
