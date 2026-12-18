package com.chatbot.bula.configs.langfuse;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum LlmCall {

    REWRITE_QUESTION("reescrever-pergunta"),
    EXPAND_SEARCH("expandir-busca"),
    ANSWER_QUESTION("gerar-resposta"),
    GENERATE_TITLE("gerar-titulo");

    public static final String PARAM = "llm.call";

    private final String label;

}
