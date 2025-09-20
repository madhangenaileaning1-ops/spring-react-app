package com.madhan.spring.service;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.text.BreakIterator;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

/**
 * VectorStoreService
 *
 * Provides:
 *  - storeTextInVectorDatabase(docId, text)  // chunk + embed + upsert
 *  - queryDataFromVectorDatabase(query, topK) -> List<SearchResult>
 *
 * Requirements:
 *  - Qdrant running at qdrantBaseUrl (e.g. http://localhost:6333)
 *  - Embedding microservice at embedderBaseUrl (e.g. http://localhost:8081/embed)
 *    The embedder MUST accept POST {"texts": [ "...", "..."]} and return {"vectors": [[..],..]}
 *
 * Notes:
 *  - This class uses Java 11+ HttpClient and Gson for JSON (add Gson dependency).
 */
public class VectorStoreService {

    private final String qdrantBaseUrl;
    private final String collectionName;
    private final String embedderBaseUrl;
    private final int vectorSize;

    private final HttpClient http;
    private final Gson gson = new Gson();

    // chunking config
    private final int targetChunkChars = 900;    // target size per chunk (characters)
    private final int sentenceOverlap = 2;       // overlap in sentences between consecutive chunks

    // batching config
    private final int embedBatchSize = 64;       // how many chunks to ask embedder at once
    private final int upsertBatchSize = 256;     // how many points to upsert per request

    public VectorStoreService(String qdrantBaseUrl, String collectionName, String embedderBaseUrl, int vectorSize) {
        this.qdrantBaseUrl = trimSlash(qdrantBaseUrl);
        this.collectionName = collectionName;
        this.embedderBaseUrl = trimSlash(embedderBaseUrl);
        this.vectorSize = vectorSize;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    // ---------- PUBLIC API ----------

    /**
     * Store the full text of a document into the vector DB.
     * Splits into sentence-aware chunks, embeds them (batched), and upserts to Qdrant in batches.
     *
     * @param docId stable document id (used as prefix for point ids)
     * @param text  full document text
     */
    public void storeTextInVectorDatabase(String docId, String text) throws IOException, InterruptedException {
        if (text == null || text.trim().isEmpty()) return;

        // 1) chunk the text into sentence-aware chunks
        List<Chunk> chunks = createSentenceChunks(docId, text, targetChunkChars, sentenceOverlap);
        if (chunks.isEmpty()) return;

        // 2) Get embeddings for chunks, batched
        List<String> chunkTexts = chunks.stream().map(c -> c.text).collect(Collectors.toList());
        List<List<Double>> embeddings = batchEmbedTexts(chunkTexts, embedBatchSize);

        if (embeddings.size() != chunkTexts.size()) {
            throw new IllegalStateException("Embedding service returned unexpected count.");
        }

        // 3) ensure collection exists
        createCollectionIfNotExists();

        // 4) upsert points in batches
        List<Map<String,Object>> pointsBatch = new ArrayList<>(upsertBatchSize);
        for (int i=0; i<chunks.size(); i++) {
            Chunk c = chunks.get(i);
            List<Double> vec = embeddings.get(i);
            Map<String,Object> payload = new HashMap<>();
            payload.put("docId", c.docId);
            payload.put("chunkIndex", c.chunkIndex);
            payload.put("start", c.start);
            payload.put("end", c.end);
            payload.put("text", c.text);

            Map<String,Object> point = new HashMap<>();
            point.put("id", c.docId + "_" + c.chunkIndex); // deterministic id
            point.put("vector", vec);
            point.put("payload", payload);

            pointsBatch.add(point);

            if (pointsBatch.size() >= upsertBatchSize || i == chunks.size()-1) {
                Map<String,Object> upsertBody = Map.of("points", pointsBatch);
                String json = gson.toJson(upsertBody);
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(qdrantBaseUrl + "/collections/" + collectionName + "/points"))
                        .header("Content-Type", "application/json")
                        .PUT(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                        .timeout(Duration.ofSeconds(30))
                        .build();

                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() >= 300) {
                    throw new IOException("Qdrant upsert failed: " + resp.statusCode() + " : " + resp.body());
                }
                pointsBatch.clear();
            }
        }
    }

    /**
     * Query the vector DB with a text query.
     * Returns topK SearchResult objects (with payload text, score and metadata).
     */
    public List<SearchResult> queryDataFromVectorDatabase(String query, int topK) throws IOException, InterruptedException {
        if (query == null || query.trim().isEmpty()) return Collections.emptyList();

        // 1) embed query
        List<List<Double>> qvecs = batchEmbedTexts(List.of(query), 1);
        if (qvecs.isEmpty()) return Collections.emptyList();
        List<Double> qvec = qvecs.get(0);

        // 2) call Qdrant search
        Map<String,Object> body = new HashMap<>();
        body.put("vector", qvec);
        body.put("limit", topK);
        body.put("with_payload", true);

        String json = gson.toJson(body);
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(qdrantBaseUrl + "/collections/" + collectionName + "/points/search"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .timeout(Duration.ofSeconds(20))
                .build();

        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() >= 300) {
            throw new IOException("Qdrant search failed: " + resp.statusCode() + " : " + resp.body());
        }

        Map<String,Object> parsed = gson.fromJson(resp.body(), new TypeToken<Map<String,Object>>(){}.getType());
        List<Map<String,Object>> results = (List<Map<String,Object>>) parsed.get("result");
        if (results == null) return Collections.emptyList();

        List<SearchResult> out = new ArrayList<>();
        for (Map<String,Object> r : results) {
            Double score = r.get("score") instanceof Number ? ((Number) r.get("score")).doubleValue() : null;
            Map<String,Object> payload = (Map<String,Object>) r.get("payload");

            String text = payload != null && payload.get("text") != null ? payload.get("text").toString() : "";
            String docId = payload != null && payload.get("docId") != null ? payload.get("docId").toString() : null;
            Integer chunkIndex = payload != null && payload.get("chunkIndex") instanceof Number ? ((Number) payload.get("chunkIndex")).intValue() : null;
            Integer start = payload != null && payload.get("start") instanceof Number ? ((Number) payload.get("start")).intValue() : null;
            Integer end = payload != null && payload.get("end") instanceof Number ? ((Number) payload.get("end")).intValue() : null;

            out.add(new SearchResult(docId, chunkIndex, text, score, start, end));
        }

        return out;
    }

    // ---------- helper and util methods ----------

    private String trimSlash(String url) {
        if (url == null) return null;
        return url.endsWith("/") ? url.substring(0, url.length()-1) : url;
    }

    // Sentence-aware chunking using BreakIterator
    private List<Chunk> createSentenceChunks(String docId, String text, int targetChars, int overlapSentences) {
        List<String> sentences = splitSentences(text);
        List<Chunk> chunks = new ArrayList<>();
        int idx = 0;
        int chunkIndex = 0;

        while (idx < sentences.size()) {
            StringBuilder sb = new StringBuilder();
            int startSentence = idx;
            int endSentence = idx;
            int charCount = 0;

            while (endSentence < sentences.size() && charCount < targetChars) {
                String s = sentences.get(endSentence);
                sb.append(s);
                charCount += s.length();
                endSentence++;
            }

            // build chunk text from startSentence..endSentence-1
            String chunkText = sb.toString().trim();
            // calculate approximate char offsets (optional)
            int startChar = approximateStartChar(sentences, startSentence);
            int endChar = startChar + chunkText.length();

            chunks.add(new Chunk(docId, chunkIndex++, startChar, endChar, chunkText));

            // advance idx with overlap
            idx = Math.max(endSentence - overlapSentences, endSentence);
            // ensure forward progress (avoid infinite loop)
            if (idx <= startSentence) idx = endSentence;
        }
        return chunks;
    }

    // approximate start char offset by summing lengths of previous sentences
    private int approximateStartChar(List<String> sentences, int startSentence) {
        int sum = 0;
        for (int i = 0; i < startSentence && i < sentences.size(); i++) sum += sentences.get(i).length();
        return sum;
    }

    // sentence splitter using BreakIterator (locale-insensitive)
    private List<String> splitSentences(String text) {
        List<String> sentences = new ArrayList<>();
        BreakIterator it = BreakIterator.getSentenceInstance(Locale.ENGLISH);
        it.setText(text);
        int start = it.first();
        for (int end = it.next(); end != BreakIterator.DONE; start = end, end = it.next()) {
            String s = text.substring(start, end).trim();
            if (!s.isEmpty()) sentences.add(s + " ");
        }
        // fallback: if no sentences detected, return full text as one element
        if (sentences.isEmpty() && text != null && !text.isEmpty()) sentences.add(text);
        return sentences;
    }

    // Batch embedding caller: splits inputs into batches and calls embedder
    private List<List<Double>> batchEmbedTexts(List<String> texts, int batchSize) throws IOException, InterruptedException {
        List<List<Double>> out = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i += batchSize) {
            int end = Math.min(texts.size(), i + batchSize);
            List<String> batch = texts.subList(i, end);
            out.addAll(callEmbedder(batch));
        }
        return out;
    }

    // call the embedding microservice: POST { "texts": [...] } -> { "vectors": [[..],..] }
    private List<List<Double>> callEmbedder(List<String> texts) throws IOException, InterruptedException {
        Map<String,Object> req = Map.of("texts", texts);
        String json = gson.toJson(req);

        HttpRequest r = HttpRequest.newBuilder()
                .uri(URI.create(embedderBaseUrl + "/embed"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .timeout(Duration.ofSeconds(60))
                .build();

        HttpResponse<String> resp = http.send(r, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() >= 300) {
            throw new IOException("Embedder returned non-OK: " + resp.statusCode() + " : " + resp.body());
        }

        Map<String,Object> parsed = gson.fromJson(resp.body(), new TypeToken<Map<String,Object>>(){}.getType());
        Object vecsObj = parsed.get("vectors");
        if (!(vecsObj instanceof List)) throw new IOException("Embedder response doesn't include 'vectors': " + resp.body());

        List<List<Double>> vectors = new ArrayList<>();
        for (Object v : (List<?>) vecsObj) {
            List<Double> doubles = ((List<?>) v).stream().map(n -> ((Number) n).doubleValue()).collect(Collectors.toList());
            vectors.add(doubles);
        }
        return vectors;
    }

    // Create collection with vector params if not exists; if exists Qdrant returns 200
    private void createCollectionIfNotExists() throws IOException, InterruptedException {
        Map<String,Object> vectors = Map.of("size", vectorSize, "distance", "Cosine");
        Map<String,Object> body = Map.of("vectors", vectors);
        String json = gson.toJson(body);

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(qdrantBaseUrl + "/collections/" + collectionName))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .timeout(Duration.ofSeconds(10))
                .build();

        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() >= 300) {
            throw new IOException("Create collection failed: " + resp.statusCode() + " : " + resp.body());
        }
    }

    // small helper types
    private static class Chunk {
        final String docId;
        final int chunkIndex;
        final int start; // approximate char offset
        final int end;
        final String text;
        Chunk(String docId, int chunkIndex, int start, int end, String text) {
            this.docId = docId; this.chunkIndex = chunkIndex; this.start = start; this.end = end; this.text = text;
        }
    }

    public static class SearchResult {
        public final String docId;
        public final Integer chunkIndex;
        public final String text;
        public final Double score;
        public final Integer start;
        public final Integer end;

        public SearchResult(String docId, Integer chunkIndex, String text, Double score, Integer start, Integer end) {
            this.docId = docId;
            this.chunkIndex = chunkIndex;
            this.text = text;
            this.score = score;
            this.start = start;
            this.end = end;
        }

        @Override
        public String toString() {
            return "SearchResult{" +
                    "docId='" + docId + '\'' +
                    ", chunkIndex=" + chunkIndex +
                    ", score=" + score +
                    ", text='" + (text != null ? (text.length() > 180 ? text.substring(0,180) + "..." : text) : null) + '\'' +
                    '}';
        }
    }
}

