package com.winggo.controller;

import com.winggo.common.BusinessException;
import com.winggo.common.ErrorCode;
import com.winggo.common.Result;
import com.winggo.security.PublicAccess;
import com.winggo.security.RequireRole;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/v1")
public class DishImageController {
    private final Path directory;

    public DishImageController(@Value("${WINGGO_UPLOAD_DIR:runtime/uploads/dishes}") String directory) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
    }

    @PostMapping("/merchant/dish-images")
    @RequireRole("MERCHANT")
    public Result<?> upload(@RequestParam("file") MultipartFile file) {
        if (file.isEmpty() || file.getSize() > 5 * 1024 * 1024) throw invalid();
        BufferedImage photo;
        // Inspect the actual decoder and dimensions before allocating pixels. Never serve the original bytes.
        try (var bytes = file.getInputStream(); var stream = ImageIO.createImageInputStream(bytes)) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw invalid();
            var reader = readers.next();
            try {
                String format = reader.getFormatName();
                if (!"JPEG".equalsIgnoreCase(format) && !"PNG".equalsIgnoreCase(format)) throw invalid();
                reader.setInput(stream, true, true);
                int w = reader.getWidth(0), h = reader.getHeight(0);
                if (w < 1 || h < 1 || (long) w*h > 24_000_000 || Math.max(w,h)>10000) throw invalid();
                ImageReadParam params = reader.getDefaultReadParam();
                int step = Math.max(1, Math.max(w,h)/1600);
                params.setSourceSubsampling(step, step, 0, 0);
                photo = reader.read(0, params);
            } finally { reader.dispose(); }
        } catch (IOException | IllegalArgumentException ex) { throw invalid(); }

        BufferedImage rgb = new BufferedImage(photo.getWidth(), photo.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        try { g.drawImage(photo, 0, 0, Color.WHITE, null); } finally { g.dispose(); }
        String name = UUID.randomUUID() + ".jpg";
        try {
            Files.createDirectories(directory);
            try (var out = Files.newOutputStream(directory.resolve(name), StandardOpenOption.CREATE_NEW)) {
                if (!ImageIO.write(rgb, "jpeg", out)) throw new IOException();
            }
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR,"图片保存失败，请检查上传目录权限和剩余空间");
        }
        return Result.success(Map.of("imageUrl", "/api/v1/dish-images/" + name));
    }

    @GetMapping("/dish-images/{name}")
    @PublicAccess
    public ResponseEntity<FileSystemResource> image(@PathVariable String name) {
        if (!name.matches("[0-9a-f-]{36}\\.jpg")) return ResponseEntity.notFound().build();
        Path file = directory.resolve(name);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).header("X-Content-Type-Options","nosniff")
                .body(new FileSystemResource(file));
    }

    private BusinessException invalid() {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, "请上传有效的 JPG 或 PNG 图片，最大 5 MB、2400 万像素");
    }
}
