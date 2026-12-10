package com.youpass.backend.controller;


import com.youpass.backend.security.CustomUserDetails;
import com.youpass.backend.service.VocabularyService;
import com.youpass.backend.service.vocabulary.ReadingVocabulary;
import com.youpass.backend.service.vocabulary.VocabularyDictionary;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/vocabulary")
public class VocabularyController {
    private final ReadingVocabulary reading;
    private final VocabularyService notebook;
    private final VocabularyDictionary dictionary;

    @GetMapping("/lookups/{id}/dictionary")
    public VocabularyDictionary.Detail lookupDictionary(@AuthenticationPrincipal CustomUserDetails user,
            @PathVariable long id,@RequestParam(defaultValue="WORD") ReadingVocabulary.Kind kind) {
        return dictionary.forLookup(user.getId(),id,kind);
    }

    @GetMapping("/cards/{id}/dictionary")
    public VocabularyDictionary.Detail cardDictionary(@AuthenticationPrincipal CustomUserDetails user,@PathVariable long id) {
        return dictionary.forCard(user.getId(),id);
    }
    @PostMapping("/submissions/{id}/lookup")
    public ReadingVocabulary.Lookup lookup(@AuthenticationPrincipal CustomUserDetails user,@PathVariable long id,
                                            @RequestBody ReadingVocabulary.Position position) {
        return reading.lookup(user.getId(),id,position);
    }
    @PutMapping("/submissions/{id}/lookups/{lookupId}/{kind}")
    public Map<String,Long> save(@AuthenticationPrincipal CustomUserDetails user,@PathVariable long id,
                                  @PathVariable long lookupId,@PathVariable ReadingVocabulary.Kind kind) {
        return Map.of("cardId",reading.save(user.getId(),id,lookupId,kind));
    }
    @GetMapping
    public List<VocabularyService.Entry> entries(@AuthenticationPrincipal CustomUserDetails user) {
        return notebook.notebook(user.getId());
    }
    @PutMapping("/reviews/{id}")
    public VocabularyService.Session open(@AuthenticationPrincipal CustomUserDetails user,@PathVariable UUID id) {
        return notebook.open(user.getId(),id);
    }
    @PutMapping("/reviews/{id}/completion")
    public VocabularyService.Session complete(@AuthenticationPrincipal CustomUserDetails user,@PathVariable UUID id,
                                              @RequestBody VocabularyService.Result result) {
        return notebook.complete(user.getId(),id,result);
    }
}
