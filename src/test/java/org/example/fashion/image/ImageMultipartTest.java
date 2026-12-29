package org.example.fashion.image;

import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Base64;
import org.example.fashion.workflow.WorkflowService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties={"spring.datasource.url=jdbc:h2:mem:image_multipart;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
                "spring.servlet.multipart.max-file-size=1KB", "spring.servlet.multipart.max-request-size=32KB"})
class ImageMultipartTest {
    static final Path storage=ImageFlowTest.temp();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("fashion.image.storage-root",() -> storage.toString());
    }
    @AfterAll static void cleanup() throws Exception { ImageFiles.removeTree(storage); }

    @Test void missingFieldsStayScopedToImageUploads(@LocalServerPort int port,
            @Autowired ObjectMapper json) throws Exception {
        String body="--MissingImageFields\r\nContent-Disposition: form-data; name=\"authorized\"\r\n\r\ntrue\r\n--MissingImageFields--\r\n";
        var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/runs/1/image-batches"))
                .header("Content-Type","multipart/form-data; boundary=MissingImageFields")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        var response=HttpClient.newHttpClient().send(request,HttpResponse.BodyHandlers.ofString());
        assertEquals(400,response.statusCode(),response.body());
        assertEquals(400,json.readTree(response.body()).at("/code").asInt());
        var materialRequest=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/runs/1/materials/files"))
                .header("Content-Type","multipart/form-data; boundary=MissingImageFields")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        var materialResponse=HttpClient.newHttpClient().send(materialRequest,HttpResponse.BodyHandlers.ofString());
        assertEquals(400,materialResponse.statusCode(),materialResponse.body());
        assertFalse(materialResponse.body().contains("图片导入"),materialResponse.body());
    }

    @Test void servletUploadLimitStillRejectsOversizedImage(@LocalServerPort int port,
            @Autowired ObjectMapper json) throws Exception {
        var body=new java.io.ByteArrayOutputStream();
        String boundary="OversizedImage";
        body.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\"files\"; filename=\"large.png\"\r\nContent-Type: image/png\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        body.write(new byte[2048]);
        body.write(("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8));
        var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/runs/1/image-batches"))
                .header("Content-Type","multipart/form-data; boundary="+boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build();
        var response=HttpClient.newHttpClient().send(request,HttpResponse.BodyHandlers.ofString());
        assertEquals(413,response.statusCode(),response.body());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").contains("application/json"),response.body());
        assertEquals(413,json.readTree(response.body()).at("/code").asInt());
        var materialRequest=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/runs/1/materials/files"))
                .header("Content-Type","multipart/form-data; boundary="+boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build();
        var materialResponse=HttpClient.newHttpClient().send(materialRequest,HttpResponse.BodyHandlers.ofString());
        assertEquals(413,materialResponse.statusCode(),materialResponse.body());
        assertFalse(materialResponse.body().contains("图片上传"),materialResponse.body());
    }

    @Test void realServletAcceptsTwentyFourFilesAndTheirRelativePaths(@LocalServerPort int port,
            @Autowired WorkflowService workflow,@Autowired JdbcTemplate db,@Autowired ObjectMapper json) throws Exception {
        String sql=Files.readString(Path.of("sql/init.sql"));
        for(String name : java.util.List.of("business_batch","clothing_image","image_mapping")) {
            int start=sql.indexOf("CREATE TABLE IF NOT EXISTS `"+name+"`");
            db.execute(sql.substring(start,sql.indexOf(" ENGINE",start)).replace(" JSON "," TEXT ")
                    .replace("COLLATE utf8mb4_0900_as_cs","").replace("uk_business","uk_multipart_"+name));
        }
        String extra=Files.readString(Path.of("sql/changes/image/20261229_image_batch_detail.sql"));
        db.execute(extra.substring(extra.indexOf("CREATE TABLE"),extra.indexOf(" ENGINE")).replace(" JSON "," TEXT "));
        Long run=workflow.create().getId();
        var body=new java.io.ByteArrayOutputStream();
        String boundary="ImageServletBoundary";
        byte[] image=Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl6KpUAAAAASUVORK5CYII=");
        for(int i=0;i<24;i++) {
            part(body,boundary,"relativePaths","nested/"+i+".png");
            body.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\"files\"; filename=\""+i+".png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(image); body.write("\r\n".getBytes(StandardCharsets.UTF_8));
        }
        part(body,boundary,"sourceRef","Servlet integration test source and license");
        part(body,boundary,"authorizedBy","Automated servlet test");
        part(body,boundary,"authorized","true");
        body.write(("--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8));
        var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+"/api/runs/"+run+"/image-batches"))
                .header("Content-Type","multipart/form-data; boundary="+boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build();
        var response=HttpClient.newHttpClient().send(request,HttpResponse.BodyHandlers.ofString());
        assertEquals(200,response.statusCode(),response.body());
        assertEquals(24,json.readTree(response.body()).at("/data/images").size());
    }

    private static void part(java.io.OutputStream body,String boundary,String name,String value) throws Exception {
        body.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\""+name+"\"\r\n\r\n"+value+"\r\n").getBytes(StandardCharsets.UTF_8));
    }
}
