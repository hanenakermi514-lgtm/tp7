package org.example.historiqueservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

// name = nom du service dans l'annuaire (spring.application.name de calcul-service)
@FeignClient(name = "CALCUL-SERVICE")
public interface CalculClient {

    // GET http://<instance>/calcul/{operateur}?a=..&b=..
    @GetMapping("/calcul/{operateur}")
    String calculer(@PathVariable("operateur") String operateur,
                    @RequestParam("a") int a,
                    @RequestParam("b") int b);
}