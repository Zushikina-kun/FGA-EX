package io.github.fate_grand_automata.llm

/**
 * Laplace (https://laplace.chaldea.center) provides FGO quest data and team compositions.
 *
 * Once implemented, [fetchTeamComp] would call the Laplace API and return a team comp string
 * that the AI can use to generate an AutoSkill command. [fetchQuestInfo] would return quest
 * metadata (enemies, recommended servants, etc.) to enrich the LLM prompt context.
 *
 * The base URL is configurable in Settings → AI / LLM → Laplace Base URL and defaults to
 * "https://laplace.chaldea.center/api/". Full implementation requires Laplace API
 * documentation; this class is a stub until that documentation is available.
 */
class LaplaceService(private val baseUrl: String = "https://laplace.chaldea.center/api/") {
    /**
     * Returns a team composition string for [questId], or null if unavailable.
     *
     * Example return value (once implemented):
     * `"Servant1=Merlin,Servant2=Oberon,Servant3=NitocrisCaster;skills=111/111/111"`
     *
     * TODO: implement HTTP call to Laplace API once endpoint documentation is confirmed.
     */
    suspend fun fetchTeamComp(questId: String): String? {
        // TODO: implement — GET ${baseUrl}teams?questId=$questId
        return null
    }

    /**
     * Returns quest metadata for [questId] as a human-readable summary, or null if unavailable.
     *
     * TODO: implement HTTP call to Laplace API once endpoint documentation is confirmed.
     */
    suspend fun fetchQuestInfo(questId: String): String? {
        // TODO: implement — GET ${baseUrl}quests/$questId
        return null
    }
}
