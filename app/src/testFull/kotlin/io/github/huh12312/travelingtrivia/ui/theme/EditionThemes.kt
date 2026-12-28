package io.github.huh12312.travelingtrivia.ui.theme

/** What this edition adds to the themes that every edition has. */
internal object EditionThemes {
    val looks = MoreLooks
    val shelves = mapOf(
        "animation" to listOf(
            "avatar-the-last-airbender", "bluey", "cars", "disney", "frozen", "futurama", "pixar", "rick-and-morty", "sailor-moon", "shrek", "spongebob",
            "studio-ghibli", "the-simpsons",
        ),
        "movies" to listOf(
            "dc", "harry-potter", "indiana-jones", "jurassic-park", "lord-of-the-rings", "marvel", "star-wars", "the-matrix", "the-mummy",
        ),
        "tv" to listOf("battlestar-galactica", "big-bang-theory", "breaking-bad", "friends", "game-of-thrones", "star-trek", "stranger-things", "the-office"),
        "games" to listOf("mario", "minecraft", "pokemon", "zelda"),
        "music" to listOf("the-beatles"),
    )

    /** The bronze of The Lord of the Rings is older than the rule for icons. */
    val dimIcons = setOf("lord-of-the-rings")
}
