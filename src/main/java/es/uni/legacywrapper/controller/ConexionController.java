package es.uni.legacywrapper.controller;

import org.springframework.web.bind.annotation.*;
import java.time.LocalDateTime;


@RestController
@RequestMapping("/api")
public class ConexionController {

    @GetMapping("/ping")
    public String ping() {
        return "Servidor operativo a las " + LocalDateTime.now();
    }

    @PostMapping("/conectar")
    public String conectar(@RequestParam String cliente) {
        System.out.println("Nuevo cliente conectado: " + cliente);
        return "Conexión recibida desde " + cliente;
    }
}
