package com.youpass.backend.service.vocabulary;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EnglishDictionaryTest {
    @Test void keepsEachAudioWithItsOwnIpaAndSkipsDifferentHeadwords() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/read",exchange -> {
            byte[] json = """
                    [{"word":"read","phonetics":[{"text":"/riːd/","audio":"//audio.example/read.mp3"},
                    {"text":"/rɛd/","audio":""}],"meanings":[{"partOfSpeech":"verb","definitions":[{"definition":"To interpret text."}]}],
                    "license":{"name":"CC BY-SA","url":"https://example.org/license"},"sourceUrls":["https://example.org/read"]},
                    {"word":"reading","phonetics":[{"audio":"https://audio.example/reading.mp3"}]}]
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type","application/json; charset=UTF-8");
            exchange.sendResponseHeaders(200,json.length);
            exchange.getResponseBody().write(json);
            exchange.close();
        });
        server.start();
        try {
            var provider = new EnglishDictionary(new ObjectMapper(),"http://127.0.0.1:"+server.getAddress().getPort());
            var entries = provider.fetch("read");
            assertEquals(1,entries.size());
            var sounds = entries.getFirst().pronunciations();
            assertEquals("/riːd/",sounds.getFirst().ipa());
            assertEquals("https://audio.example/read.mp3",sounds.getFirst().audioUrl());
            assertEquals("/rɛd/",sounds.getLast().ipa());
            assertNull(sounds.getLast().audioUrl());
            assertEquals("CC BY-SA",entries.getFirst().license().name());
            assertTrue(provider.fetch("bear the cost").isEmpty());
        } finally {
            server.stop(0);
        }
    }
}
