package com.youpass.backend.service.vocabulary;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

@Component
public class EnglishDictionary {
    public record License(String name,String url) {}
    public record Pronunciation(String ipa,String audioUrl,String sourceUrl,License license) {}
    public record Sense(String partOfSpeech,String definitionEn,String meaningVi) {}
    public record Entry(String word,List<Pronunciation> pronunciations,List<Sense> senses,
                        List<String> sourceUrls,License license) {}

    private final RestClient http;
    private final ObjectMapper json;

    public EnglishDictionary(ObjectMapper json,@Value("${app.dictionary.base-url:https://api.dictionaryapi.dev/api/v2/entries/en}") String baseUrl) {
        this.json = json;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(4));
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    public List<Entry> fetch(String term) {
        String body;
        try {
            body = http.get().uri("/{term}",term).retrieve().body(String.class);
        } catch (HttpClientErrorException.NotFound missing) {
            return List.of();
        }
        try {
            JsonNode rows = json.readTree(body);
            if (rows==null || !rows.isArray() || rows.isEmpty()) throw new IllegalStateException("Invalid dictionary response");
            var entries = new ArrayList<Entry>();
            for (var row : rows) {
                String word = row.path("word").asText("");
                if (!word.equalsIgnoreCase(term)) continue;
                var sounds = new LinkedHashSet<Pronunciation>();
                for (var p : row.path("phonetics")) {
                    String ipa = text(p,"text");
                    String audio = https(text(p,"audio"));
                    if (ipa!=null || audio!=null)
                        sounds.add(new Pronunciation(ipa,audio,https(text(p,"sourceUrl")),license(p)));
                }
                String fallback = text(row,"phonetic");
                if (fallback!=null && sounds.stream().noneMatch(p -> fallback.equals(p.ipa())))
                    sounds.add(new Pronunciation(fallback,null,null,null));
                var senses = new LinkedHashSet<Sense>();
                for (var meaning : row.path("meanings")) {
                    for (var definition : meaning.path("definitions")) {
                        String en = text(definition,"definition");
                        if (en!=null) senses.add(new Sense(text(meaning,"partOfSpeech"),en,null));
                    }
                }
                var urls = new ArrayList<String>();
                for (var link : row.path("sourceUrls")) {
                    String url = https(link.asText());
                    if (url!=null) urls.add(url);
                }
                if (!senses.isEmpty() || !sounds.isEmpty())
                    entries.add(new Entry(word,List.copyOf(sounds),List.copyOf(senses),urls,license(row)));
            }
            return entries;
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("Invalid dictionary JSON",ex);
        }
    }

    private static String text(JsonNode node,String key) {
        String value = node.path(key).asText(null);
        return value==null || value.isBlank() ? null : value.strip();
    }
    private static License license(JsonNode node) {
        var l = node.path("license");
        return l.isObject() ? new License(text(l,"name"),https(text(l,"url"))) : null;
    }
    private static String https(String url) {
        if (url==null) return null;
        try {
            var uri = URI.create(url.startsWith("//") ? "https:"+url : url);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost()!=null && uri.getUserInfo()==null ? uri.toString() : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
