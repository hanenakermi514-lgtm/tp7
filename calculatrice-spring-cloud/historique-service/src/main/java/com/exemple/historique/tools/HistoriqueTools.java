package com.exemple.historique.tools;
import org.example.historiqueservice.model.Operation; // paquetages du TP3/TP4 ;
import org.example.historiqueservice.service.OperationService; // adaptez si vous avez des
import org.example.historiqueservice.client.CalculGrpcClient; // sous-paquetages (model, service, client)
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.stream.Collectors;
// Les operations de l'historique exposees comme OUTILS MCP.
// Memes dependances qu'OperationController (TP6) : stockage + client gRPC vers calcul-service.
@Component
public class HistoriqueTools {
    private static final List<String> OPERATEURS =
            List.of("somme", "soustraction", "produit", "division");
    private final OperationService operationService;
    private final CalculGrpcClient calculGrpcClient;
    public HistoriqueTools(OperationService operationService, CalculGrpcClient calculGrpcClient) {
        this.operationService = operationService;
        this.calculGrpcClient = calculGrpcClient;
    }
    @McpTool(name = "enregistrerOperation",
            description = "Enregistre une operation dans l'historique de la calculatrice : "
                    + "calcule le resultat puis le conserve avec un numero. "
                    + "Operateurs acceptes : somme, soustraction, produit, division.")

    public String enregistrerOperation(
            @McpToolParam(description = "Operateur : somme, soustraction, produit ou division",
                    required = true) String operateur,
            @McpToolParam(description = "Premier operande a", required = true) int a,
            @McpToolParam(description = "Second operande b", required = true) int b) {
        System.out.println("[historique-service] MCP enregistrerOperation " + operateur + " " + a +
                " " + b);
        if (!OPERATEURS.contains(operateur)) {
            return "Echec : operateur inconnu : " + operateur;
        }
        try {
// Le resultat est demande a calcul-service en gRPC (TP6, etape D.2)
            double resultat = calculGrpcClient.calculer(operateur, a, b).getResultat();
// Lombok @AllArgsConstructor (TP4, C.7) : id, operateur, a, b, resultat ;
// l'id est attribue par OperationService.ajouter (TP3, F.4)
            Operation op = operationService.ajouter(new Operation(0, operateur, a, b, resultat));
            return "Operation n°" + op.getId() + " enregistree : " + operateur + " de "
                    + a + " et " + b + " = " + resultat;
        } catch (StatusRuntimeException e) {
            if (e.getStatus().getCode() == Status.Code.INVALID_ARGUMENT) {
// calcul-service a refuse (division par 0, limite...) : message pour le LLM
                return "Echec de l'enregistrement : " + e.getStatus().getDescription();
            }
            return "Echec : calcul-service injoignable (gRPC " + e.getStatus().getCode() + ")";
        } catch (IllegalStateException e) { // aucune instance dans l'annuaire
            return "Echec : " + e.getMessage();
        }
    }
    @McpTool(name = "listerOperations",
            description = "Liste toutes les operations enregistrees dans l'historique, avec leur numero")
    public String listerOperations() {
        System.out.println("[historique-service] MCP listerOperations");
        List<Operation> ops = operationService.lister();
        if (ops.isEmpty()) return "L'historique est vide.";
        return ops.stream()
                .map(op -> "n°" + op.getId() + " : " + op.getOperateur() + " de " + op.getA()
                        + " et " + op.getB() + " = " + op.getResultat())
                .collect(Collectors.joining("\n"));
    }
    @McpTool(name = "lireOperation",
            description = "Retourne une operation de l'historique a partir de son numero (id)")
    public String lireOperation(
            @McpToolParam(description = "Numero (id) de l'operation", required = true) int id) {
        System.out.println("[historique-service] MCP lireOperation " + id);
        Operation op = operationService.lire(id); // null si l'id n'existe pas (TP3, F.4)
        if (op == null) return "Aucune operation ne porte le numero " + id;
        return "Operation n°" + op.getId() + " : " + op.getOperateur() + " de " + op.getA()
                + " et " + op.getB() + " = " + op.getResultat();
    }
}