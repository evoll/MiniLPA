package moe.sekiu.minilpa.model

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class LanguagePackTest
{
    @Test
    fun everyLanguagePackMatchesTheLanguageModel()
    {
        val yaml = Yaml(configuration = YamlConfiguration(strictMode = false))
        val descriptor = Language.serializer().descriptor
        val expectedKeys = (0 until descriptor.elementsCount).map(descriptor::getElementName).toSet()
        val languageDirectory = Path.of("src/main/languages")

        Files.list(languageDirectory).use { paths ->
            paths.filter { it.fileName.toString().endsWith(".yaml") }.forEach { path ->
                val translations = yaml.decodeFromString<Map<String, String>>(Files.readString(path))
                assertEquals(expectedKeys, translations.keys, "Language keys differ in ${path.fileName}")
            }
        }
    }
}
