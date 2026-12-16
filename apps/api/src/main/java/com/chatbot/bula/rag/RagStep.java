package com.chatbot.bula.rag;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum RagStep {

    REWRITE_QUESTION("reescrever-pergunta"),
    EXPAND_SEARCH("expandir-busca"),
    ANSWER_QUESTION("gerar-resposta");

    public static final String PARAM = "rag.step";

    private final String label;

}
