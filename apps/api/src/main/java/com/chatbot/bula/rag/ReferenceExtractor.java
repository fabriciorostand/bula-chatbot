package com.chatbot.bula.rag;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.AdvisorParams;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
public class ReferenceExtractor {

    private final ChatClient referenceChatClient;
    private final PromptTemplate referenceExtractionTemplate;
    private final DocumentCatalog documentCatalog;

    public QuestionReferences extract(String question, String previousMessages) {
        ExtractedReferences extracted = referenceChatClient.prompt()
                .user(referenceExtractionTemplate.render(Map.of("question", question, "history", previousMessages)))
                .advisors(AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT)
                .call()
                .entity(ExtractedReferences.class);

        List<LegalCitation> citations = extracted.citations()
                .stream()
                .filter(ExtractedReferences.Citation::citesArticle)
                .map(citation -> citation.toLegalCitation(scopeOf(citation)))
                .distinct()
                .toList();

        return new QuestionReferences(citations, documentsIn(extracted));
    }

    private String scopeOf(ExtractedReferences.Citation citation) {
        return documentCatalog.named(List.of(citation.norm()))
                .stream()
                .findFirst()
                .orElse(citation.norm());
    }

    private List<String> documentsIn(ExtractedReferences extracted) {
        List<String> norms = Stream.concat(extracted.norms().stream(), extracted.citations().stream().map(ExtractedReferences.Citation::norm))
                .filter(norm -> !norm.isBlank())
                .toList();

        return documentCatalog.named(norms);
    }

}
