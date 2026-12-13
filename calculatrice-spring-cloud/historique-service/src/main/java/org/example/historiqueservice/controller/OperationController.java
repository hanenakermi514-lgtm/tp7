package org.example.historiqueservice.controller;

import com.exemple.calcul.grpc.CalculReponse;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.example.historiqueservice.client.CalculGrpcClient;
import org.example.historiqueservice.config.HistoriqueParams;
import org.example.historiqueservice.model.Operation;
import org.example.historiqueservice.service.OperationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/operations")
public class OperationController {

    private static final List<String> OPERATEURS =
            List.of("somme", "soustraction", "produit", "division");

    private final OperationService operationService;
    private final CalculGrpcClient calculGrpcClient;
    private final HistoriqueParams params;   // propriétés historique.*

    public OperationController(OperationService operationService,
                               CalculGrpcClient calculGrpcClient,
                               HistoriqueParams params) {
        this.operationService = operationService;
        this.calculGrpcClient = calculGrpcClient;
        this.params = params;
    }

    // Demande le résultat à calcul-service en gRPC (instance choisie par
    // CalculGrpcClient) et le range dans l'opération. Retourne une réponse
    // d'erreur si le calcul est impossible, null sinon.
    private ResponseEntity<Object> calculer(Operation op) {
        if (op.getOperateur() == null || !OPERATEURS.contains(op.getOperateur())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("erreur", "Operateur inconnu : " + op.getOperateur()));
        }
        try {
            CalculReponse reponse = calculGrpcClient.calculer(op.getOperateur(),
                    op.getA(), op.getB());
            op.setResultat(reponse.getResultat()); // double, sans parseDouble
            return null;
        } catch (StatusRuntimeException e) {
            // Diagnostic : affiche le code, la description et la cause réelle de l'échec gRPC
            System.err.println("[historique-service] gRPC erreur : " + e.getStatus());
            if (e.getStatus().getCode() == Status.Code.INVALID_ARGUMENT) {
                // calcul-service a refusé la requête (division par 0, opérande hors limite) :
                // on transmet sa description
                String description = e.getStatus().getDescription();
                return ResponseEntity.badRequest()
                        .body(Map.of("erreur", description != null ? description : "Requete invalide"));
            }
            // UNAVAILABLE, DEADLINE_EXCEEDED, UNKNOWN... : instance injoignable ou en erreur
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("erreur", "calcul-service injoignable (gRPC "
                            + e.getStatus().getCode() + ")"));
        } catch (IllegalStateException e) {
            // Aucune instance de calcul-service dans l'annuaire
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("erreur", e.getMessage()));
        }
    }

    @PostMapping
    public ResponseEntity<Object> creer(@RequestBody Operation op) {
        // refuse l'operation si l'historique a atteint la taille configuree
        if (operationService.lister().size() >= params.getMaxOperations()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("erreur", "Historique plein : "
                            + params.getMaxOperations() + " operations au maximum"));
        }
        ResponseEntity<Object> erreur = calculer(op);
        if (erreur != null) return erreur;
        Operation cree = operationService.ajouter(op);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(cree.getId()).toUri();
        return ResponseEntity.created(location).body(cree);
    }

    @GetMapping
    public List<Operation> lister() {
        return operationService.lister();
    }

    @GetMapping("/{id}")
    public ResponseEntity<Operation> lire(@PathVariable("id") int id) {
        Operation op = operationService.lire(id);
        return op == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(op);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Object> modifier(@PathVariable("id") int id,
                                           @RequestBody Operation op) {
        if (!operationService.existe(id)) return ResponseEntity.notFound().build();
        ResponseEntity<Object> erreur = calculer(op);
        if (erreur != null) return erreur;
        operationService.remplacer(id, op);
        return ResponseEntity.ok(op);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> supprimer(@PathVariable("id") int id) {
        return operationService.supprimer(id) == null
                ? ResponseEntity.notFound().build()
                : ResponseEntity.noContent().build();
    }

}