package com.portafolio.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

@Service
public class ArchivoService {

    public record Guardado(String nombre, String original) { }

    private final Path carpeta;

    public ArchivoService(@Value("${portafolio.carpeta-subidas}") String ruta) throws IOException {
        this.carpeta = Paths.get(ruta).toAbsolutePath().normalize();
        Files.createDirectories(carpeta);
    }

    /** Guarda el archivo con un nombre aleatorio, validando la extensión. */
    public Guardado guardar(MultipartFile f, Collection<String> extensiones) throws IOException {
        if (f == null || f.isEmpty()) throw new IllegalArgumentException("Selecciona un archivo.");
        String original = Paths.get(Objects.requireNonNullElse(f.getOriginalFilename(), "archivo")).getFileName().toString();
        String ext = original.contains(".") ? original.substring(original.lastIndexOf('.') + 1).toLowerCase() : "";
        if (!extensiones.contains(ext))
            throw new IllegalArgumentException("Archivo no válido. Extensiones permitidas: " + extensiones);
        String nombre = UUID.randomUUID() + "." + ext;
        Files.copy(f.getInputStream(), carpeta.resolve(nombre));
        return new Guardado(nombre, original);
    }

    /** Evidencias: cualquier formato, sin usar su extension como ruta de almacenamiento. */
    public Guardado guardarDocumento(MultipartFile f) throws IOException {
        if (f == null || f.getOriginalFilename() == null || f.getOriginalFilename().isBlank())
            throw new IllegalArgumentException("Selecciona un archivo.");
        String ruta = f.getOriginalFilename().replace('\\', '/');
        String original = ruta.substring(ruta.lastIndexOf('/') + 1);
        if (original.isBlank() || original.equals(".") || original.equals("..")
                || original.length() > 255 || original.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Nombre de archivo no valido (maximo 255 caracteres).");
        if (f.getSize() > 100L * 1024 * 1024)
            throw new IllegalArgumentException("El archivo supera los 100 MB.");
        String nombre = UUID.randomUUID() + ".bin";
        Path destino = carpeta.resolve(nombre);
        try (var entrada = f.getInputStream()) {
            Files.copy(entrada, destino);
        } catch (IOException e) {
            Files.deleteIfExists(destino);
            throw e;
        }
        return new Guardado(nombre, original);
    }

    public void borrar(String nombre) {
        if (nombre == null || nombre.isBlank()) return;
        try {
            Path p = carpeta.resolve(nombre).normalize();
            if (p.startsWith(carpeta)) Files.deleteIfExists(p);
        } catch (IOException ignorado) { }
    }

    public ResponseEntity<Resource> responder(String guardado, String original, boolean adjunto) throws IOException {
        Path p = carpeta.resolve(guardado).normalize();
        if (!p.startsWith(carpeta) || !Files.exists(p)) return ResponseEntity.notFound().build();
        Resource recurso = new UrlResource(p.toUri());
        MediaType tipo = adjunto ? MediaType.APPLICATION_OCTET_STREAM
                : MediaTypeFactory.getMediaType(recurso).orElse(MediaType.APPLICATION_OCTET_STREAM);
        ContentDisposition cd = (adjunto ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename(original, StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().contentType(tipo).header(HttpHeaders.CONTENT_DISPOSITION, cd.toString())
                .header("X-Content-Type-Options", "nosniff").body(recurso);
    }
}
