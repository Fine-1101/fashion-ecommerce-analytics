package org.example.fashion.image;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Pattern;

final class ImageFiles {
    private ImageFiles() {}
    static final Pattern NAMED = Pattern.compile("(?i)^(?:yz\\([1-5]\\)|yc|ya(?:\\(\\d+\\))?|yo\\([1-5]\\)|yk|yb\\([12]\\)|o\\([1-3]\\))\\.(?:jpg|jpeg|png|webp)$");
    static final Pattern POSTER = Pattern.compile("(?i)^ya(?:\\(\\d+\\))?\\.(?:jpg|jpeg|png|webp)$");

    static String relative(String value) {
        if (value == null || value.isBlank() || value.length() > 500)
            throw bad("图片相对路径为空或过长");
        String path = value.replace('\\','/');
        if (path.startsWith("/") || path.indexOf(':') >= 0 || path.chars().anyMatch(c -> c < 32))
            throw bad("图片相对路径不合法");
        for (String part : path.split("/", -1)) {
            if (part.isBlank() || part.equals(".") || part.equals("..") || part.endsWith(".") || part.endsWith(" ")
                    || part.matches(".*[<>\"|?*].*")
                    || part.matches("(?i)(?:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\\..*)?"))
                throw bad("图片相对路径包含不允许的目录或文件名");
        }
        return path;
    }

    static String fileName(String path) { return path.substring(path.lastIndexOf('/') + 1); }
    static String stem(String path) {
        String name = fileName(path);
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(0, dot);
    }
    static String extension(String path) {
        int index=path.lastIndexOf('.');
        return index<0 ? "" : path.substring(index).toLowerCase(Locale.ROOT);
    }

    static String mediaType(String path, byte[] signature) {
        String ext = extension(path);
        if ((ext.equals(".jpg") || ext.equals(".jpeg")) && signature.length >= 3
                && (signature[0]&255)==255 && (signature[1]&255)==216 && (signature[2]&255)==255) return "image/jpeg";
        if (ext.equals(".png") && signature.length >= 8
                && Arrays.equals(Arrays.copyOf(signature,8),new byte[]{(byte)137,80,78,71,13,10,26,10})) return "image/png";
        if (ext.equals(".webp") && signature.length >= 12
                && new String(signature,0,4,java.nio.charset.StandardCharsets.US_ASCII).equals("RIFF")
                && new String(signature,8,4,java.nio.charset.StandardCharsets.US_ASCII).equals("WEBP")) return "image/webp";
        throw bad("仅支持内容与扩展名一致的 JPG、PNG、WebP 图片");
    }

    static String hash(Path path) throws IOException {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = Files.newInputStream(path)) {
                byte[] buffer = new byte[32768];
                for (int count; (count=input.read(buffer)) >= 0;) digest.update(buffer,0,count);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    static Path conflict(Path output, String target) throws IOException {
        if (!Files.exists(output, LinkOption.NOFOLLOW_LINKS)) return null;
        if (!Files.isDirectory(output, LinkOption.NOFOLLOW_LINKS)) return output;
        String desired = stem(target);
        try (var files = Files.list(output)) {
            return files.filter(p -> p.getFileName().toString().equalsIgnoreCase(target)
                    || stem(p.getFileName().toString()).equalsIgnoreCase(desired)).findFirst().orElse(null);
        }
    }

    static void directories(Path root, Path target) throws IOException {
        Path base = root.toAbsolutePath().normalize();
        Path path = target.toAbsolutePath().normalize();
        if (!path.startsWith(base)) throw bad("输出路径超出图片工作目录");
        Files.createDirectories(base);
        if (Files.isSymbolicLink(base)) throw bad("图片工作目录不能是符号链接");
        Path cursor = base;
        for (Path part : base.relativize(path)) {
            cursor = cursor.resolve(part);
            if (Files.isSymbolicLink(cursor)) throw bad("图片目录不能包含符号链接");
            try { Files.createDirectory(cursor); } catch (FileAlreadyExistsException e) {
                if (!Files.isDirectory(cursor,LinkOption.NOFOLLOW_LINKS)) throw e;
            }
        }
    }

    // A temporary copy is published using an exclusive hard link. Existing targets are never replaced.
    static Published publish(Path source, Path target, String expectedHash) throws IOException {
        Path temp = Files.createTempFile(target.getParent(), ".image-", ".tmp");
        boolean owned = false;
        try {
            Files.copy(source,temp,StandardCopyOption.REPLACE_EXISTING);
            if (!hash(temp).equals(expectedHash)) throw new IOException("源图片内容已变化，请重新导入");
            try { Files.createLink(target,temp); owned = true; }
            catch (UnsupportedOperationException | FileSystemException e) {
                if (e instanceof FileAlreadyExistsException || Files.exists(target,LinkOption.NOFOLLOW_LINKS)) throw e;
                try (var input=Files.newInputStream(temp);
                     var output=Files.newOutputStream(target,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE)) {
                    owned = true;
                    input.transferTo(output);
                }
            }
            return new Published(target,Files.readAttributes(target,BasicFileAttributes.class).fileKey(),expectedHash);
        } catch (IOException | RuntimeException e) {
            if (owned) Files.deleteIfExists(target);
            throw e;
        } finally { Files.deleteIfExists(temp); }
    }

    record Published(Path path, Object fileKey, String sha256) {
        void compensate() throws IOException {
            if (Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)
                    && Objects.equals(fileKey,Files.readAttributes(path,BasicFileAttributes.class).fileKey())
                    && sha256.equals(hash(path))) Files.delete(path);
        }
    }

    static void removeTree(Path ownedPath) throws IOException {
        if (!Files.exists(ownedPath)) return;
        try (var paths=Files.walk(ownedPath)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }
    static ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
}
