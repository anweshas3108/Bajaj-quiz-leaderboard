# Quiz Leaderboard Application

A Java application that fetches quiz events from an API, aggregates scores, and submits a leaderboard.

## Setup

1. Replace `YOUR_REG_NO_HERE` in `QuizLeaderboardApp.java` with your actual registration number
2. Build and run using Maven:

```bash
# Compile the project
mvn compile

# Run the application
mvn exec:java

# Or run directly
mvn compile exec:java
```

## What it does

1. Polls the quiz API 10 times with 5-second delays
2. Deduplicates events using roundId + participant combination
3. Aggregates scores by participant
4. Sorts leaderboard by total score (descending)
5. Submits final leaderboard to the API

## Dependencies

- Jackson Databind for JSON processing
- Java 11+ HTTP client for API calls
