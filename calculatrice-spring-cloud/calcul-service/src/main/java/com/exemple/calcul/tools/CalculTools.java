package com.exemple.calcul.tools;

import org.example.calculservice.service.Calculatrice;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class CalculTools {

    private final Calculatrice calculService;
    private final Environment env;

    @Value("${server.port}")
    private int port;

    public CalculTools(Calculatrice calculService, Environment env) {
        this.calculService = calculService;
        this.env = env;
    }

    private void verifierLimite(int a, int b) {
        int max = env.getProperty("calcul.max-operande", Integer.class, Integer.MAX_VALUE);
        if (Math.abs(a) > max || Math.abs(b) > max) {
            throw new IllegalArgumentException("Erreur : operande hors limite (max " + max + ")");
        }
    }

    @McpTool(name = "somme",
            description = "Additionne deux nombres entiers a et b et retourne a + b")
    public int somme(
            @McpToolParam(description = "Premier nombre entier", required = true) int a,
            @McpToolParam(description = "Second nombre entier", required = true) int b) {
        verifierLimite(a, b);
        System.out.println("[calcul-service:" + port + "] MCP somme " + a + "+" + b);
        return calculService.somme(a, b);
    }

    @McpTool(name = "soustraction",
            description = "Soustrait b de a et retourne a - b")
    public int soustraction(
            @McpToolParam(description = "Nombre de depart a", required = true) int a,
            @McpToolParam(description = "Nombre a retirer b", required = true) int b) {
        verifierLimite(a, b);
        System.out.println("[calcul-service:" + port + "] MCP soustraction " + a + "-" + b);
        return calculService.soustraction(a, b);
    }

    @McpTool(name = "produit",
            description = "Multiplie deux nombres entiers et retourne a * b")
    public int produit(
            @McpToolParam(description = "Premier facteur a", required = true) int a,
            @McpToolParam(description = "Second facteur b", required = true) int b) {
        verifierLimite(a, b);
        System.out.println("[calcul-service:" + port + "] MCP produit " + a + "*" + b);
        return calculService.produit(a, b);
    }

    @McpTool(name = "division",
            description = "Divise a par b et retourne le quotient decimal a / b. Echoue si b vaut 0.")
    public double division(
            @McpToolParam(description = "Dividende a", required = true) int a,
            @McpToolParam(description = "Diviseur b, different de 0", required = true) int b) {
        verifierLimite(a, b);
        System.out.println("[calcul-service:" + port + "] MCP division " + a + "/" + b);
        try {
            return calculService.division(a, b);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Erreur : " + e.getMessage());
        }
    }
}