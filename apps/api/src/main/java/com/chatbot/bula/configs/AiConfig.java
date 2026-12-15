package com.chatbot.bula.configs;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.memory.repository.jdbc.JdbcChatMemoryRepository;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.generation.augmentation.QueryAugmenter;
import org.springframework.ai.rag.postretrieval.document.DocumentPostProcessor;
import org.springframework.ai.rag.preretrieval.query.transformation.CompressionQueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

@Configuration
public class AiConfig {

    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    @Value("classpath:prompts/system-prompt.st")
    private Resource SystemPrompt;

    @Bean
    public ChatMemory chatMemory(JdbcChatMemoryRepository repository) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(repository)
                .maxMessages(15)
                .build();
    }

    @Bean
    public ChatClient chatClient(ChatClient.Builder builder, ChatMemory chatMemory, VectorStore vectorStore) {
        ChatClient.Builder transformerClient = builder.build().mutate()
                .defaultOptions(OllamaChatOptions.builder()
                        .model("qwen2.5:3b-instruct")
                        .temperature(0.0)
                        .seed(42)
                        .numPredict(160));

        CompressionQueryTransformer compression = CompressionQueryTransformer.builder()
                .chatClientBuilder(transformerClient)
                .promptTemplate(new PromptTemplate("""
                        A partir do histórico da conversa e da pergunta atual de acompanhamento, reescreva uma
                        consulta autônoma, completa e específica para buscar nos documentos da base de
                        conhecimento (leis e instruções normativas federais sobre licitações).
                        - Nunca troque o número da lei, da instrução normativa ou do artigo mencionado na
                          pergunta atual por outro; se ela citar um documento específico (número no formato
                          1.234/5678), mantenha exatamente esse número na consulta.
                        - Resolva pronomes e referências ao histórico (ela, dela, isso, esse) pelo assunto do histórico.
                        - Responda somente com a consulta reescrita, em uma única linha, sem explicação e sem repetir estas instruções.
                        - Inclua norma, artigo e termos técnicos úteis à busca, incluindo os termos da pergunta
                          atual e do histórico quando ajudarem a busca.
                        - Se o histórico não alterar a pergunta, reescreva-a mantendo o sentido e os números
                          citados, acrescentando termos técnicos quando ajudarem; não acrescente documento
                          diferente do citado na pergunta atual.

                        Exemplo:
                        Histórico:
                        USER: Qual é o prazo de validade das propostas?
                        ASSISTANT: O prazo consta do instrumento convocatório e vale para todos os participantes.
                        Pergunta atual: Ele pode ser prorrogado?
                        Consulta autônoma: prazo de validade das propostas prorrogação instrumento convocatório

                        Histórico da conversa:
                        {history}

                        Pergunta atual:
                        {query}

                        Consulta autônoma:"""))
                .build();

        QueryTransformer rewrite = query -> {
            Query compressed = compression.transform(
                    query.mutate().text(cleanQuery(query.text())).build());
            String candidate = firstLine(compressed.text());
            if (isUsableRewrite(candidate, cleanQuery(query.text()))) {
                log.debug("RAG rewrite historySize={} candidate=[{}]", query.history().size(), candidate);
                return query.mutate().text(candidate).build();
            }
            String fallback = contextualFallback(query);
            log.debug("RAG rewrite REJEITADA historySize={} candidate=[{}] fallback=[{}]",
                    query.history().size(), candidate, fallback);
            return query.mutate().text(fallback).build();
        };

        DocumentPostProcessor articleFilter = (query, documents) -> {
            if (documents.size() < 3 || !hasArticleReference(query.text())) {
                return documents;
            }
            Map<String, List<Document>> groups = new LinkedHashMap<>();
            List<Document> withoutArticle = new ArrayList<>();
            for (Document document : documents) {
                String article = metadata(document, "artigo", "");
                if (article.isBlank()) {
                    withoutArticle.add(document);
                } else {
                    String key = metadata(document, "documento", metadata(document, "source", "")) + "|" + article;
                    groups.computeIfAbsent(key, k -> new ArrayList<>()).add(document);
                }
            }
            String bestKey = null;
            int bestQuantity = -1;
            double bestScore = -1.0;
            int bestFirstIndex = Integer.MAX_VALUE;
            for (Map.Entry<String, List<Document>> group : groups.entrySet()) {
                int quantity = group.getValue().size();
                double highScore = group.getValue().stream()
                        .mapToDouble(document -> document.getScore() == null ? -1.0 : document.getScore())
                        .max().orElse(-1.0);
                int firstIndex = documents.indexOf(group.getValue().get(0));
                boolean best = quantity > bestQuantity
                        || (quantity == bestQuantity && highScore > bestScore)
                        || (quantity == bestQuantity && highScore == bestScore
                                && firstIndex < bestFirstIndex);
                if (best) {
                    bestKey = group.getKey();
                    bestQuantity = quantity;
                    bestScore = highScore;
                    bestFirstIndex = firstIndex;
                }
            }
            if (bestKey == null || bestQuantity < 3 || bestQuantity * 2 < documents.size()) {
                return documents;
            }
            List<Document> filtered = new ArrayList<>(groups.get(bestKey));
            filtered.sort(Comparator
                    .comparing((Document d) -> metadata(d, "documento", metadata(d, "source", "")))
                    .thenComparingInt(d -> metadataInt(d, "page"))
                    .thenComparingInt(d -> metadataInt(d, "chunk")));
            filtered.addAll(withoutArticle);
            return filtered;
        };

        ChatClient expansionClient = transformerClient.build();
        DocumentRetriever retriever = query -> {
            boolean byArticle = hasArticleReference(query.text());
            int totalLimit = byArticle ? 6 : 12;
            int perQuery = byArticle ? 6 : 8;
            List<String> queries = expandQueries(expansionClient, query.text());
            Map<String, Document> best = new LinkedHashMap<>();
            for (String searchQuery : queries) {
                List<Document> found = vectorStore.similaritySearch(SearchRequest.builder()
                        .query(searchQuery)
                        .topK(perQuery)
                        .similarityThreshold(0.45)
                        .build());
                if (found == null) {
                    continue;
                }
                for (Document document : found) {
                    String key = document.getId() != null ? document.getId() : document.getText();
                    Document current = best.get(key);
                    if (current == null || (document.getScore() != null
                            && (current.getScore() == null || document.getScore() > current.getScore()))) {
                        best.put(key, document);
                    }
                }
            }
            List<Document> documents = best.values().stream()
                    .sorted(Comparator.comparing((Document d) -> d.getScore() == null ? -1.0 : d.getScore()).reversed())
                    .limit(totalLimit)
                    .toList();
            log.debug("RAG retrieve queries={} docs={}", queries,
                    documents.stream()
                            .map(d -> metadata(d, "documento", metadata(d, "source", ""))
                                    + "|art" + metadata(d, "artigo", "?")
                                    + "|chunk" + metadata(d, "chunk", "?")
                                    + "|score=" + d.getScore())
                            .toList());
            return documents;
        };

        QueryAugmenter queryAugmenter = ContextualQueryAugmenter.builder()
                .allowEmptyContext(true)
                .documentFormatter(documents -> {
                    List<String> revoked = documents.stream()
                            .filter(d -> "Revogada".equalsIgnoreCase(metadata(d, "status", "")))
                            .map(d -> metadata(d, "documento", metadata(d, "source", "")))
                            .distinct()
                            .toList();
                    String warning = revoked.isEmpty() ? "" :
                            "\nATENÇÃO: documentos do contexto com status Revogada: " + String.join(", ", revoked)
                                    + ". Comece a resposta destacando essa revogação e não os apresente como regras vigentes.";
                    return documents.stream()
                            .map(document -> {
                                String status = metadata(document, "status", "");
                                String documentName = metadata(document, "documento", metadata(document, "source", ""));
                                String prefix = "[documento: " + documentName
                                        + (status.isBlank() ? "" : ", status: " + status) + "] ";
                                return prefix + document.getText();
                            })
                            .collect(java.util.stream.Collectors.joining("\n")) + warning;
                })
                .promptTemplate(new PromptTemplate("""
                        Informações de contexto recuperadas da base de conhecimento:

                        ---------------------
                        {context}
                        ---------------------

                        Com base exclusivamente nas informações acima, responda à pergunta. Você pode combinar
                        informações de vários trechos e artigos diferentes quando eles descreverem etapas
                        complementares de um mesmo processo ou instituto; nesse caso, organize a resposta na
                        ordem em que as etapas ocorrem e cite o artigo de cada trecho. Resuma com suas próprias
                        palavras, em tópicos curtos (uma etapa ou ponto por tópico), sem transcrever artigos
                        inteiros. Se parte da resposta estiver nos trechos e parte não, responda a parte que
                        estiver nos trechos e indique claramente o que não foi localizado. Nunca responda apenas
                        que não sabe ou não conhece sem antes apresentar o que os trechos informam sobre o tema.
                        Se o aviso ao final do contexto indicar documentos com status Revogada, destaque no
                        início da resposta que essas normas estão revogadas e não as apresente como regras vigentes.
                        Se a pergunta pedir comparação ou diferenças entre documentos ou dispositivos, confronte
                        os trechos correspondentes de cada documento presentes no contexto, ponto a ponto, mesmo
                        que nenhum trecho enuncie expressamente a comparação; não conclua que a informação não
                        foi localizada apenas por não haver uma afirmação comparativa pronta nos trechos.
                        Os prefixos [documento: ..., status: ...] antes de cada trecho são metadados internos
                        de identificação: nunca os copie literalmente na resposta nem os cite como artigo ou
                        fundamento; ao citar, use o nome do documento e o artigo do trecho. Cite o número do
                        artigo somente quando ele aparecer no trecho correspondente ao fato citado; se o trecho
                        não indicar o artigo, cite apenas o documento e o tema, sem número.

                        Pergunta: {query}

                        Resposta:"""))
                .build();

        RetrievalAugmentationAdvisor ragAdvisor = RetrievalAugmentationAdvisor.builder()
                .queryTransformers(rewrite)
                .documentPostProcessors(articleFilter)
                .documentRetriever(retriever)
                .queryAugmenter(queryAugmenter)
                .build();

        return builder
                .defaultSystem(SystemPrompt)
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(chatMemory).build(),
                        ragAdvisor
                )
                .build();
    }

    private static String cleanQuery(String text) {
        return text == null ? "" : text.replaceAll("\\s*/no_think\\s*$", "").trim();
    }

    /**
     * Consulta original seguida de até 3 consultas alternativas complementares
     * geradas a partir dela, para recuperar trechos de aspectos distintos do
     * mesmo tema que uma única consulta de embedding pode não alcançar.
     * Alternativas que introduzam ou troquem identificadores (documentos,
     * artigos) da consulta original são descartadas; em caso de falha,
     * vale só a consulta original.
     */
    private static List<String> expandQueries(ChatClient transformerClient, String query) {
        List<String> queries = new ArrayList<>();
        queries.add(query);
        try {
            String expansion = transformerClient.prompt()
                    .user("""
                            Gere até 3 consultas de busca curtas, em formato de palavras-chave (não perguntas
                            completas), complementares à consulta abaixo, para recuperar trechos de uma base
                            de documentos. Identifique aspectos distintos do tema (por exemplo: categorias
                            envolvidas, procedimentos, critérios, requisitos, prazos ou valores relacionados)
                            e escreva uma consulta por aspecto, combinando o tema com os termos técnicos
                            daquele aspecto.
                            - Cada consulta deve ser breve (no máximo 12 palavras) e diferente das demais em
                              foco, não uma paráfrase da consulta original.
                            - Preserve exatamente números e nomes mencionados; não introduza números,
                              artigos ou documentos não mencionados.
                            - Responda somente com as consultas, uma por linha, sem numeração nem explicação.
                            Exemplo:
                            Consulta: diferenças entre contratação direta e licitação
                            Resposta:
                            contratação direta dispensa inexigibilidade hipóteses limites valores
                            licitação modalidades critérios de julgamento procedimentos fases
                            Consulta: """ + query)
                    .call().content();
            if (expansion == null || expansion.isBlank()) {
                return queries;
            }
            Set<String> seen = new HashSet<>();
            seen.add(normalize(query));
            for (String line : expansion.lines().toList()) {
                String candidate = line.trim().replaceAll("^(?:[-*•]\\s*|\\d+[.)]\\s*)", "").trim();
                if (candidate.length() < 10 || candidate.length() > 200) {
                    continue;
                }
                if (!seen.add(normalize(candidate))) {
                    continue;
                }
                if (!sameIdentifiers(candidate, query)) {
                    continue;
                }
                if (queries.stream().anyMatch(q -> jaccard(q, candidate) > 0.7)) {
                    continue;
                }
                queries.add(candidate);
                if (queries.size() == 4) {
                    break;
                }
            }
        } catch (RuntimeException e) {
            log.debug("RAG expand queries failed, using original only: {}", e.getMessage());
        }
        log.debug("RAG expand queries={}", queries);
        return queries;
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    // A consulta alternativa pode omitir identificadores da original (busca
    // temática ampla), mas nunca introduzir documento ou artigo novo.
    private static boolean sameIdentifiers(String candidate, String original) {
        return documentIdentifiers(original).containsAll(documentIdentifiers(candidate))
                && articleIdentifiers(original).containsAll(articleIdentifiers(candidate));
    }

    private static double jaccard(String a, String b) {
        Set<String> tokensA = new HashSet<>(List.of(normalize(a).split(" ")));
        Set<String> tokensB = new HashSet<>(List.of(normalize(b).split(" ")));
        tokensA.remove("");
        tokensB.remove("");
        Set<String> intersection = new HashSet<>(tokensA);
        intersection.retainAll(tokensB);
        Set<String> union = new HashSet<>(tokensA);
        union.addAll(tokensB);
        return union.isEmpty() ? 0.0 : (double) intersection.size() / union.size();
    }

    private static Set<String> documentIdentifiers(String text) {
        Set<String> ids = new HashSet<>();
        Matcher matcher = Pattern.compile("\\d{1,3}(?:\\.\\d{3})+(?:/\\d{4})?|\\b\\d{2,3}/\\d{4}\\b").matcher(text);
        while (matcher.find()) {
            ids.add(matcher.group().split("/")[0].replace(".", ""));
        }
        return ids;
    }

    private static Set<String> articleIdentifiers(String text) {
        Set<String> ids = new HashSet<>();
        Matcher matcher = Pattern.compile("(?i)\\bart\\.?(?:º|°|o)?\\s*(\\d+)").matcher(text);
        while (matcher.find()) {
            ids.add(matcher.group(1));
        }
        return ids;
    }

    private static String firstLine(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        return text.lines()
                .map(String::trim)
                .filter(line -> !line.isBlank())
                .findFirst()
                .map(line -> line
                        .replaceAll("(?i)^consulta autônoma:\\s*", "")
                        .replaceAll("(?i)^consulta reescrita:\\s*", "")
                        .replaceAll("^\"|\"$", "")
                        .trim())
                .orElse("");
    }

    private static boolean isUsableRewrite(String candidate, String original) {
        if (candidate == null || candidate.length() < 15 || candidate.length() > 300
                || candidate.endsWith(":")) {
            return false;
        }
        String lower = candidate.toLowerCase(Locale.ROOT);
        boolean usable = !lower.contains("consulta original")
                && !lower.contains("não incluía")
                && !lower.contains("não estava relacionada")
                && !lower.contains("seria:")
                && !lower.contains("consulta reescrita")
                && !lower.contains("histórico")
                && !lower.contains("pergunta atual")
                && !lower.contains("{history}")
                && !lower.contains("{query}");
        return usable && preservesIdentifiers(candidate, original);
    }

    private static boolean preservesIdentifiers(String candidate, String original) {
        String compactCandidate = candidate.toLowerCase(Locale.ROOT).replaceAll("[\\s.]", "");
        Matcher ids = Pattern.compile("\\d{1,3}(?:\\.\\d{3})+(?:/\\d{4})?|\\b\\d{2,3}/\\d{4}\\b")
                .matcher(original);
        while (ids.find()) {
            String base = ids.group().split("/")[0].replace(".", "");
            if (!compactCandidate.contains(base)) {
                return false;
            }
        }
        Matcher articles = Pattern.compile("(?i)\\bart\\.?(?:º|°|o)?\\s*(\\d+)").matcher(original);
        while (articles.find()) {
            String article = articles.group(1);
            if (!Pattern.compile("(?i)(?:art\\.?(?:º|°|o)?\\s*|artigo\\s*)" + article + "\\b")
                    .matcher(candidate).find()) {
                return false;
            }
        }
        return true;
    }

    private static String contextualFallback(Query query) {
        String current = cleanQuery(query.text());
        boolean anaphoric = current.matches("(?i).*\\b(ela|dele|dela|delas|deles|isso|esse|essa|esses|essas|desse|dessa|disso|nele|nela)\\b.*")
                || current.split("\\s+").length <= 5;
        if (!anaphoric) {
            return current;
        }
        List<Message> history = query.history();
        for (int i = history.size() - 1; i >= 0; i--) {
            Message message = history.get(i);
            if (message.getMessageType() != MessageType.USER) {
                continue;
            }
            String previous = cleanQuery(message.getText());
            if (!previous.isBlank() && !previous.equals(current)) {
                return previous + " " + current;
            }
        }
        return current;
    }

    private static boolean hasArticleReference(String text) {
        return text != null && Pattern.compile("(?i)\\b(?:art\\.?(?:º|°|o)?\\s*\\d+|artigo\\s*\\d+)")
                .matcher(text).find();
    }

    private static String metadata(Document document, String key, String standard) {
        Object value = document.getMetadata().get(key);
        return value == null ? standard : String.valueOf(value);
    }

    private static int metadataInt(Document document, String key) {
        Object value = document.getMetadata().get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (RuntimeException e) {
            return 0;
        }
    }

}
