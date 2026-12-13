package com.exemple.assistant.agent;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.stereotype.Service;

@Service
public class CalculatriceAgent {

    private final ChatClient chatClient;

    public CalculatriceAgent(ChatClient.Builder builder,
                             ChatMemory chatMemory,
                             ToolCallbackProvider outils) {
        this.chatClient = builder
                .defaultSystem("""
                        Tu es l'assistant de la calculatrice. Tu reponds en francais, brievement.
                        Pour TOUT calcul (somme, soustraction, produit, division), tu dois
                        obligatoirement utiliser les outils fournis :
                        tu ne calcules jamais toi-meme, meme si le calcul est simple.
                        Pour enregistrer, lister ou relire des operations, utilise les
                        outils de l'historique. Si une question ne concerne ni les
                        calculs ni l'historique, reponds exactement : JE NE SAIS PAS.
                        Quand un outil renvoie une erreur, explique-la a l'utilisateur
                        sans l'inventer.
                        """)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .defaultTools(outils)
                .build();
    }

    public String repondre(String conversationId, String question) {
        return chatClient.prompt()
                .user(question)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .call()
                .content();
    }
}