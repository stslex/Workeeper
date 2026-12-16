import io.github.stslex.workeeper.StrictJson
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class StrictJsonTest {

    @Test
    fun parsesNestedRosterAndHostFloor() {
        val roster = StrictJson.readRosterText(
            """
            {
              "core:ui:mvi": {
                "io.example.SampleTest": ["passes()"]
              }
            }
            """.trimIndent(),
        )
        assertEquals(listOf("passes()"), roster["core:ui:mvi"]?.get("io.example.SampleTest"))

        val floor = StrictJson.readHostFloorText(
            """
            {
              "minimumSuites": 10,
              "minimumTestcases": 42,
              "allowedSkipped": ["a.B#c"]
            }
            """.trimIndent(),
        )
        assertEquals(10, floor.minimumSuites)
        assertEquals(42, floor.minimumTestcases)
        assertEquals(setOf("a.B#c"), floor.allowedSkipped)
    }

    @Test
    fun rejectsDuplicateKeys() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            StrictJson.parse("""{"a": 1, "a": 2}""")
        }
        assertEquals(true, error.message?.contains("Duplicate JSON key"), error.message)
    }

    @Test
    fun rejectsDuplicateTestNamesInRoster() {
        assertThrows(IllegalArgumentException::class.java) {
            StrictJson.readRosterText(
                """
                {
                  "core:ui:mvi": {
                    "io.example.SampleTest": ["same", "same"]
                  }
                }
                """.trimIndent(),
            )
        }
    }
}
