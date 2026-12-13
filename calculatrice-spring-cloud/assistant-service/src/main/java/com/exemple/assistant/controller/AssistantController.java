package com.exemple.assistant.controller;
import com.exemple.assistant.agent.CalculatriceAgent;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.Arrays;
import java.util.List;
@RestController
public class AssistantController {
    private final CalculatriceAgent agent;
    private final ToolCallbackProvider outilsMcp;
    public AssistantController(CalculatriceAgent agent, ToolCallbackProvider outilsMcp) {
        this.agent = agent;
        this.outilsMcp = outilsMcp;
    }
    // Une question en francais ; la conversation "tp7" par defaut (memoire)
    @GetMapping(value = "/chat", produces = MediaType.TEXT_PLAIN_VALUE)
    public String chat(@RequestParam("question") String question,
                       @RequestParam(name = "conversation", defaultValue = "tp7")

                       String conversation) {

        System.out.println("[assistant-service] (" + conversation + ") question : " + question);
        String reponse = agent.repondre(conversation, question);
        System.out.println("[assistant-service] (" + conversation + ") reponse : " + reponse);
        return reponse;
    }
    // Noms des outils decouverts sur les serveurs MCP : verifie la connexion aux deux serveurs
    @GetMapping("/outils")
    public List<String> outils() {
        return Arrays.stream(outilsMcp.getToolCallbacks())
                .map(tc -> tc.getToolDefinition().name())
                .toList();
    }
}