package ingestion

import java.io.File
import model.IncomingEvent

object CsvEventLoader {

    fun load(path: String): List<IncomingEvent> {

        val file = File(path)

        require(file.exists()) { "CSV file not found: $path" }

        val lines = file.readLines().filter { it.isNotBlank() }

        if (lines.isEmpty()) {
            return emptyList()
        }

        val header = lines.first().split(",").map { it.trim() }

        val requiredColumns = listOf("source", "user_id", "timestamp", "skills", "confidence_score")

        for (column in requiredColumns) {
            require(column in header) { "Missing CSV column: $column" }
        }

        val indexes = requiredColumns.associateWith { header.indexOf(it) }

        val result = mutableListOf<IncomingEvent>()

        for ((lineNumber, line) in lines.drop(1).withIndex()) {

            try {

                val values = line.split(",")

                val source = values[indexes["source"]!!].trim()

                val userId = values[indexes["user_id"]!!].trim()

                val timestamp = values[indexes["timestamp"]!!].trim()

                val skills =
                        values[indexes["skills"]!!].split(";").map { it.trim() }.filter {
                            it.isNotBlank()
                        }

                val confidence = values[indexes["confidence_score"]!!].trim().toDouble()

                result +=
                        IncomingEvent(
                                source = source,
                                user_id = userId,
                                timestamp = timestamp,
                                skills = skills,
                                confidence_score = confidence
                        )
            } catch (e: Exception) {

                println("Skipping malformed CSV row ${lineNumber + 2}: ${e.message}")
            }
        }

        return result
    }
}
