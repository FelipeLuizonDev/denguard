package com.denguard.support;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Rotas que existem só nos testes, para provocar cada tipo de erro sem criar rota falsa em produção.
 */
@RestController
@RequestMapping("/api/test")
public class ErrorProbeController {

    /** Corpo de exemplo com regras de validação. */
    public record SampleRequest(
            @NotBlank @Size(max = 5) String name,
            @NotBlank @Email String email,
            @NotNull @Min(1) Integer age) {
    }

    @PostMapping("/validation")
    public SampleRequest validation(@Valid @RequestBody SampleRequest request) {
        return request;
    }

    @GetMapping("/param")
    public int param(@RequestParam int page) {
        return page;
    }

    @GetMapping("/items/{id}")
    public long item(@PathVariable long id) {
        return id;
    }

    @GetMapping("/boom")
    public String boom() {
        throw new IllegalStateException("falha interna: select * from users where email = 'x'");
    }

    @GetMapping("/admin-only")
    @PreAuthorize("hasRole('ADMIN')")
    public String adminOnly() {
        return "ok";
    }

    /** Upload multipart, para provar o limite de tamanho antes da rota de denúncia (T1.05). */
    @PostMapping(path = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public long upload(@RequestPart("photo") MultipartFile photo) {
        return photo.getSize();
    }
}
