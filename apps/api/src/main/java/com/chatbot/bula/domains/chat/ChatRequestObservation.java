package com.chatbot.bula.domains.chat;

import com.chatbot.bula.domains.message.dtos.MessageResponse;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.observation.contextpropagation.ObservationThreadLocalAccessor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.function.Supplier;

@Component
@RequiredArgsConstructor
public class ChatRequestObservation {

    public static final String NAME = "chat-request";
    public static final String CLIENT_DISCONNECTED = "cliente-desconectou";

    private final ObservationRegistry observationRegistry;

    public Observation start(ChatRequestContext context) {
        return Observation.createNotStarted(NAME, () -> context, observationRegistry)
                .start();
    }

    public <T> T beforeStream(Observation chatRequest, Supplier<T> steps) {
        try {
            return chatRequest.scoped(steps);
        } catch (RuntimeException exception) {
            chatRequest.stop();
            throw exception;
        }
    }

    public Flux<MessageResponse> untilStreamEnds(Observation chatRequest, Flux<MessageResponse> stream) {
        return stream
                .doOnError(chatRequest::error)
                .doOnCancel(() -> registerDisconnection(chatRequest))
                .doFinally(signal -> chatRequest.stop())
                .contextWrite(context -> context.put(ObservationThreadLocalAccessor.KEY, chatRequest));
    }

    private void registerDisconnection(Observation chatRequest) {
        Observation.createNotStarted(CLIENT_DISCONNECTED, observationRegistry)
                .parentObservation(chatRequest)
                .start()
                .stop();
    }

}
