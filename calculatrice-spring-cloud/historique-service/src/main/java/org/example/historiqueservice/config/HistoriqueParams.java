package org.example.historiqueservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

// historique.max-operations -> maxOperations (tirets -> camelCase)
// Spring remplit les attributs par les setters, et les re-remplit apres un refresh
@ConfigurationProperties(prefix = "historique")
@Getter @Setter @ToString
public class HistoriqueParams {
    private int maxOperations;
    private String message;
}