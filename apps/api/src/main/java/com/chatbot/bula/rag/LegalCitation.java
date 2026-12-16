package com.chatbot.bula.rag;

public record LegalCitation(

        String article,
        String paragraph,
        String clause,
        String subclause,
        String scope

) {

    public boolean citesWholeArticle() {
        return paragraph == null && clause == null && subclause == null;
    }

}
