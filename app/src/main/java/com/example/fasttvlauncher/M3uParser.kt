package com.example.fasttvlauncher

data class ChannelItem(
    val name: String,
    val url: String,
    val group: String,
    val logo: String,
    val tags: Set<String>,
    val isCustom: Boolean = false
)

object M3uParser {

    private val MARATHI_KEYS = listOf(
        "marathi", "sahyadri", "majha", "lokmat", "24 taas", "24taas", "saam", "tv9 marathi",
        "lokshahi", "zee marathi", "zee talkies", "zee yuva", "star pravah", "colors marathi",
        "sony marathi", "pudhari", "jai maharashtra", "maharashtra", "shevgaon", "pune", "mumbai"
    )

    private val HINDI_KEYS = listOf(
        "hindi", "aaj tak", "ndtv india", "zee news", "india tv", "republic bharat", "abp news",
        "news18 india", "sony sab", "star plus", "colors", "zee tv", "dd national", "dd news",
        "b4u", "dangal", "shemaroo", "star gold", "sony max", "bollywood", "india"
    )

    fun parse(content: String, isCustom: Boolean = false): List<ChannelItem> {
        val out = mutableListOf<ChannelItem>()
        val seen = HashSet<String>()
        var pendingName = ""
        var pendingGroup = ""
        var pendingLogo = ""

        val lines = content.lineSequence()
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                pendingGroup = extractAttr(line, "group-title")
                pendingLogo = extractAttr(line, "tvg-logo")
                val comma = line.lastIndexOf(',')
                pendingName = if (comma >= 0 && comma < line.length - 1) {
                    line.substring(comma + 1).trim()
                } else {
                    "Live Channel"
                }
            } else if (!line.startsWith("#") && (line.startsWith("http://") || line.startsWith("https://"))) {
                if (seen.add(line)) {
                    val name = pendingName.ifEmpty { "Live Channel ${out.size + 1}" }
                    val tags = classify(name, pendingGroup).toMutableSet()
                    if (isCustom) tags.add("Custom")
                    out.add(
                        ChannelItem(
                            name = name,
                            url = line,
                            group = pendingGroup.ifEmpty { if (isCustom) "Custom" else "General" },
                            logo = pendingLogo,
                            tags = tags,
                            isCustom = isCustom
                        )
                    )
                }
                pendingName = ""
                pendingGroup = ""
                pendingLogo = ""
            }
        }
        return out
    }

    private fun extractAttr(line: String, attr: String): String {
        val pattern = Regex("""$attr="([^"]*)"""", RegexOption.IGNORE_CASE)
        return pattern.find(line)?.groupValues?.getOrNull(1)?.trim() ?: ""
    }

    private fun classify(name: String, group: String): Set<String> {
        val text = "$name $group".lowercase()
        val tags = mutableSetOf("All")
        if (MARATHI_KEYS.any { text.contains(it) }) tags.add("Marathi")
        if (HINDI_KEYS.any { text.contains(it) }) tags.add("Hindi")
        if (text.contains("news") || text.contains("majha") || text.contains("taas") ||
            text.contains("lokmat") || text.contains("saam") || text.contains("lokshahi") ||
            text.contains("aaj tak") || text.contains("ndtv") || text.contains("pudhari")
        ) tags.add("News")
        if (text.contains("sport") || text.contains("cricket") || text.contains("espn") ||
            text.contains("sony ten") || text.contains("sony six") || text.contains("star sports") ||
            text.contains("dd sports")
        ) tags.add("Sports")
        if (text.contains("movie") || text.contains("cinema") || text.contains("talkies") ||
            text.contains("gold") || text.contains("max") || text.contains("b4u movies") ||
            text.contains("bollywood") || text.contains("hollywood") || text.contains("filmrise") ||
            text.contains("warner") || text.contains("fox action") || text.contains("mgm")
        ) tags.add("Movies")
        if (text.contains("music") || text.contains("9xm") || text.contains("mtv") ||
            text.contains("zing") || text.contains("mastiii") || text.contains("b4u music") ||
            text.contains("7s music") || text.contains("sony mix") || text.contains("zoom") ||
            text.contains("vh1") || text.contains("hits")
        ) tags.add("Music")
        if (text.contains("info") || text.contains("discovery") || text.contains("nat geo") ||
            text.contains("national geographic") || text.contains("history") || text.contains("travel") ||
            text.contains("animal planet") || text.contains("bbc earth") || text.contains("nasa") ||
            text.contains("science") || text.contains("epic") || text.contains("tlc") ||
            text.contains("documentary")
        ) tags.add("Info")
        if (text.contains("entertain") || text.contains("general") ||
            text.contains("star") || text.contains("zee") || text.contains("colors") ||
            text.contains("sony") || text.contains("dd ") || text.contains("dangal")
        ) tags.add("Entertainment")
        return tags
    }
}
