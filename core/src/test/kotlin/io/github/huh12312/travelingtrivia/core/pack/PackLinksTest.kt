package io.github.huh12312.travelingtrivia.core.pack

import io.github.huh12312.travelingtrivia.core.pack.PackLink.File
import io.github.huh12312.travelingtrivia.core.pack.PackLink.Folder
import io.github.huh12312.travelingtrivia.core.pack.PackLink.Host
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PackLinksTest {
    @Test
    fun `the address of a page about a file becomes the address of the file`() {
        assertEquals(File("https://raw.githubusercontent.com/ann/quiz/main/themes/rivers.txt"), PackLinks.parse("https://github.com/ann/quiz/blob/main/themes/rivers.txt"))
        assertEquals(File("https://raw.githubusercontent.com/ann/quiz/main/rivers.txt"), PackLinks.parse("https://raw.githubusercontent.com/ann/quiz/main/rivers.txt"))
        assertEquals(File("https://gitlab.com/ann/group/quiz/-/raw/main/rivers.txt"), PackLinks.parse("gitlab.com/ann/group/quiz/-/blob/main/rivers.txt"))
        assertEquals(File("https://gist.githubusercontent.com/ann/0123abcd/raw"), PackLinks.parse("https://gist.github.com/ann/0123abcd"))
        assertEquals(File("https://pastebin.com/raw/Ab12Cd34"), PackLinks.parse("https://pastebin.com/Ab12Cd34"))
        assertEquals(File("https://www.dropbox.com/scl/fi/x/rivers.txt?rlkey=k&dl=1"), PackLinks.parse("https://www.dropbox.com/scl/fi/x/rivers.txt?rlkey=k&dl=0"))
        assertEquals(File("https://drive.google.com/uc?export=download&id=1AbC"), PackLinks.parse("https://drive.google.com/file/d/1AbC/view?usp=sharing"))
        assertEquals(File("https://example.org/quiz/rivers.txt"), PackLinks.parse("  https://example.org/quiz/rivers.txt "))
    }

    @Test
    fun `a project or a folder in one is a place to choose from`() {
        assertEquals(Folder(Host.GITHUB, "github.com", "ann/quiz", null, ""), PackLinks.parse("ann/quiz"))
        assertEquals(Folder(Host.GITHUB, "github.com", "ann/quiz", null, ""), PackLinks.parse("https://github.com/ann/quiz/"))
        assertEquals(Folder(Host.GITHUB, "github.com", "ann/quiz", "main", "themes/history"), PackLinks.parse("https://github.com/ann/quiz/tree/main/themes/history"))
        assertEquals(Folder(Host.GITLAB, "gitlab.com", "ann/group/quiz", null, ""), PackLinks.parse("https://gitlab.com/ann/group/quiz"))
        assertEquals(Folder(Host.GITLAB, "git.example.org", "ann/quiz", "v2", "themes"), PackLinks.parse("https://git.example.org/ann/quiz/-/tree/v2/themes"))
    }

    @Test
    fun `only https is followed`() {
        assertNull(PackLinks.parse("http://example.org/rivers.txt"))
        assertNull(PackLinks.parse("file:///sdcard/rivers.txt"))
        assertNull(PackLinks.parse("content://downloads/1"))
        assertNull(PackLinks.parse("rivers"))
        assertNull(PackLinks.parse(""))
    }

    @Test
    fun `where a folder is listed and where its files are`() {
        val hub = Folder(Host.GITHUB, "github.com", "ann/quiz", "my branch", "themes")
        assertEquals("https://api.github.com/repos/ann/quiz/contents/themes?ref=my%20branch", PackLinks.listing(hub))
        assertEquals("https://api.github.com/repos/ann/quiz/contents/", PackLinks.listing(hub.copy(ref = null, path = "")))
        assertEquals("https://raw.githubusercontent.com/ann/quiz/HEAD/themes/rivers.txt", PackLinks.fileUrl(hub.copy(ref = null).into("rivers.txt")))
        val lab = Folder(Host.GITLAB, "gitlab.com", "ann/group/quiz", null, "")
        assertEquals("https://gitlab.com/api/v4/projects/ann%2Fgroup%2Fquiz/repository/tree?per_page=100&path=", PackLinks.listing(lab))
        assertEquals("https://gitlab.com/ann/group/quiz/-/raw/HEAD/themes/rivers.txt", PackLinks.fileUrl(lab.into("themes").into("rivers.txt")))
    }

    @Test
    fun `a listing shows theme files and folders and nothing else`() {
        val hub = Folder(Host.GITHUB, "github.com", "ann/quiz", null, "")
        val entries = PackLinks.entries(
            hub,
            """[
              {"name": "README.md", "type": "file", "size": 900, "download_url": "https://raw.githubusercontent.com/ann/quiz/main/README.md"},
              {"name": "rivers.txt", "type": "file", "size": 4200, "download_url": "https://raw.githubusercontent.com/ann/quiz/main/rivers.txt"},
              {"name": "Castles.json", "type": "file", "size": 9000, "download_url": null},
              {"name": "package.json", "type": "file", "size": 10},
              {"name": ".github", "type": "dir"},
              {"name": "history", "type": "dir"}
            ]""",
        )
        assertEquals(
            listOf(
                PackLinks.Entry("Castles.json", false, "https://raw.githubusercontent.com/ann/quiz/HEAD/Castles.json", 9000),
                PackLinks.Entry("rivers.txt", false, "https://raw.githubusercontent.com/ann/quiz/main/rivers.txt", 4200),
                PackLinks.Entry("history", true),
            ),
            entries,
        )
        val lab = Folder(Host.GITLAB, "gitlab.com", "ann/quiz", "main", "themes")
        assertEquals(
            listOf(PackLinks.Entry("rivers.txt", false, "https://gitlab.com/ann/quiz/-/raw/main/themes/rivers.txt"), PackLinks.Entry("more", true)),
            PackLinks.entries(lab, """[{"name":"more","type":"tree","path":"themes/more"},{"name":"rivers.txt","type":"blob","path":"themes/rivers.txt"}]"""),
        )
        assertNull(PackLinks.entries(hub, """{"message": "Not Found"}"""))
    }

    @Test
    fun `names for a place and for a file`() {
        assertEquals("github.com/ann/quiz/themes", PackLinks.label(Folder(Host.GITHUB, "github.com", "ann/quiz", "main", "themes")))
        assertEquals("example.org/quiz/rivers.txt", PackLinks.label(File("https://www.example.org/quiz/rivers.txt")))
        assertEquals("Rivers of the world", PackLinks.nameFrom("themes/rivers-of-the_world.txt"))
    }
}
