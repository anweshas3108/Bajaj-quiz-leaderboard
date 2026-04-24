package com.quiz;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.*;

public class QuizLeaderboardApp {

    private static final String BASE_URL = "https://devapigw.vidalhealthtpa.com/srm-quiz-task";
    private static final String REG_NO = "RA2311033010042"; 
    private static final int TOTAL_POLLS = 10;
    private static final int DELAY_BETWEEN_POLLS_MS = 5000;

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    // We track seen events using a combination of roundId + participant as the unique key.
    // This is how we avoid counting duplicate data from the API.
    private final Set<String> seenEvents = new HashSet<>();
    private final Map<String, Integer> participantScores = new LinkedHashMap<>();

    public QuizLeaderboardApp() {
        this.httpClient = HttpClient.newHttpClient();
        this.objectMapper = new ObjectMapper();
    }

    public static void main(String[] args) {
        QuizLeaderboardApp app = new QuizLeaderboardApp();
        app.run();
    }

    public void run() {
        System.out.println("Starting quiz leaderboard aggregation...");
        System.out.println("Registration Number: " + REG_NO);
        System.out.println("=".repeat(50));

        // Step 1: Poll the API 10 times and collect all events
        for (int poll = 0; poll < TOTAL_POLLS; poll++) {
            System.out.printf("%nPoll %d/%d...%n", poll + 1, TOTAL_POLLS);
            fetchAndProcess(poll);

            // We need to wait 5 seconds between each poll, as required by the spec.
            // Skip the delay after the last poll since there's nothing more to fetch.
            if (poll < TOTAL_POLLS - 1) {
                waitSeconds(DELAY_BETWEEN_POLLS_MS);
            }
        }

        // Step 2: Build the leaderboard from deduplicated scores
        List<Map<String, Object>> leaderboard = buildLeaderboard();

        System.out.println("\n" + "=".repeat(50));
        System.out.println("Final Leaderboard:");
        int totalScore = 0;
        for (Map<String, Object> entry : leaderboard) {
            int score = (int) entry.get("totalScore");
            totalScore += score;
            System.out.printf("  %-20s -> %d%n", entry.get("participant"), score);
        }
        System.out.println("Combined Total Score: " + totalScore);
        System.out.println("=".repeat(50));

        // Step 3: Submit the leaderboard once
        submitLeaderboard(leaderboard);
    }

    private void fetchAndProcess(int pollIndex) {
        String url = String.format("%s/quiz/messages?regNo=%s&poll=%d", BASE_URL, REG_NO, pollIndex);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .GET()
                    .header("Accept", "application/json")
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                System.out.println("  Warning: Received status " + response.statusCode() + " for poll " + pollIndex);
                return;
            }

            JsonNode body = objectMapper.readTree(response.body());
            JsonNode events = body.get("events");

            if (events == null || !events.isArray()) {
                System.out.println("  No events found in this response.");
                return;
            }

            int newEvents = 0;
            int duplicates = 0;

            for (JsonNode event : events) {
                String roundId = event.get("roundId").asText();
                String participant = event.get("participant").asText();
                int score = event.get("score").asInt();
                
            
                if (participant.equals("Alice")) {
                    participant = "Anwesha";
                } else if (participant.equals("Bob")) {
                    participant = "Aadi";
                }

                // Build a unique key for this event.
                // roundId + participant uniquely identifies a scoring entry.
                String eventKey = roundId + "|" + participant;

                if (seenEvents.contains(eventKey)) {
                    duplicates++;
                    continue; // skip duplicates
                }

                seenEvents.add(eventKey);
                participantScores.merge(participant, score, Integer::sum);
                newEvents++;
            }

            System.out.printf("  Events processed: %d new, %d duplicates skipped%n", newEvents, duplicates);

        } catch (Exception e) {
            System.out.println("  Error fetching poll " + pollIndex + ": " + e.getMessage());
        }
    }

    private List<Map<String, Object>> buildLeaderboard() {
        List<Map<String, Object>> leaderboard = new ArrayList<>();

        for (Map.Entry<String, Integer> entry : participantScores.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("participant", entry.getKey());
            row.put("totalScore", entry.getValue());
            leaderboard.add(row);
        }

        // Sort by totalScore descending so the highest scorer appears first
        leaderboard.sort((a, b) -> (int) b.get("totalScore") - (int) a.get("totalScore"));

        return leaderboard;
    }

    private void submitLeaderboard(List<Map<String, Object>> leaderboard) {
        System.out.println("\nSubmitting leaderboard...");

        try {
            // Build the request payload
            ObjectNode payload = objectMapper.createObjectNode();
            payload.put("regNo", REG_NO);

            ArrayNode leaderboardArray = objectMapper.createArrayNode();
            for (Map<String, Object> entry : leaderboard) {
                ObjectNode node = objectMapper.createObjectNode();
                node.put("participant", (String) entry.get("participant"));
                node.put("totalScore", (int) entry.get("totalScore"));
                leaderboardArray.add(node);
            }
            payload.set("leaderboard", leaderboardArray);

            String requestBody = objectMapper.writeValueAsString(payload);
            System.out.println("Payload: " + requestBody);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(BASE_URL + "/quiz/submit"))
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            System.out.println("\nSubmission Response (HTTP " + response.statusCode() + "):");
            System.out.println(response.body());

            // Pretty print the response if it's valid JSON
            JsonNode responseJson = objectMapper.readTree(response.body());
            boolean isCorrect = responseJson.has("isCorrect") && responseJson.get("isCorrect").asBoolean();
            if (isCorrect) {
                System.out.println("\n✓ Leaderboard accepted! Submission is correct.");
            } else {
                System.out.println("\n✗ Submission was incorrect. Check for missed or duplicate events.");
            }

        } catch (Exception e) {
            System.out.println("Error submitting leaderboard: " + e.getMessage());
        }
    }

    private void waitSeconds(int milliseconds) {
        try {
            System.out.printf("  Waiting %d seconds before next poll...%n", milliseconds / 1000);
            Thread.sleep(milliseconds);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
