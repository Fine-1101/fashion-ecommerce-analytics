package org.example.fashion.image;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.imageio.ImageIO;
import org.example.fashion.ai.AiService;
import org.example.fashion.ai.dto.ImageFeatures;
import org.example.fashion.image.entity.ImageMapping;
import org.example.fashion.image.mapper.ImageMappingMapper;
import org.example.fashion.workflow.WorkflowService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import static org.example.fashion.image.ImageModels.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Model responses in this class are test doubles and never constitute live model evidence. */
@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:image_module;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ImageFlowTest {
    static final Path storage=temp();
    static Path temp() { try { return Files.createTempDirectory("fashion-image-tests-"); } catch(Exception e) { throw new RuntimeException(e); } }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry properties) {
        properties.add("fashion.image.storage-root",() -> storage.toString());
    }
    @MockitoSpyBean ImageService service;
    @Autowired WorkflowService workflow;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired WebApplicationContext context;
    @MockitoBean AiService ai;
    MockMvc mvc;

    @BeforeAll void schema() throws Exception {
        String sql=Files.readString(Path.of("sql/init.sql"));
        for(String name : List.of("business_batch","clothing_image","image_mapping")) {
            int start=sql.indexOf("CREATE TABLE IF NOT EXISTS `"+name+"`");
            db.execute(sql.substring(start,sql.indexOf(" ENGINE",start)).replace(" JSON "," TEXT ")
                    .replace("COLLATE utf8mb4_0900_as_cs","").replace("uk_business","uk_image_"+name));
        }
        String extra=Files.readString(Path.of("sql/changes/image/20261229_image_batch_detail.sql"));
        db.execute(extra.substring(extra.indexOf("CREATE TABLE"),extra.indexOf(" ENGINE")).replace(" JSON "," TEXT "));
        mvc=MockMvcBuilders.webAppContextSetup(context).build();
    }
    @BeforeEach void model() {
        reset(ai,service);
        when(ai.recognize(anyLong(),anyLong(),any(byte[].class),anyString()))
                .thenReturn(new ImageFeatures(9007199254740993L,true,"FRONT","UPPER",false,false,List.of()));
    }
    @AfterAll void cleanup() throws Exception { ImageFiles.removeTree(storage); }
    byte[] png(int number) throws Exception {
        BufferedImage image=new BufferedImage(3,3,BufferedImage.TYPE_INT_RGB);
        image.setRGB(0,0,number);
        var output=new ByteArrayOutputStream();
        ImageIO.write(image,"png",output);
        return output.toByteArray();
    }
    BatchView upload(Long run,int count) throws Exception {
        var files=new ArrayList<org.springframework.web.multipart.MultipartFile>();
        var paths=new ArrayList<String>();
        for(int i=0;i<count;i++) { files.add(new MockMultipartFile("files",i+".png","image/png",png(i+1))); paths.add("product/nested/"+i+".png"); }
        return service.upload(run,files,paths,"测试专用图片及许可说明","测试授权人",true,null);
    }
    BatchView ready(Long run,int count) throws Exception {
        var view=upload(run,count);
        service.recognize(run,Long.valueOf(view.batchId()));
        return service.preview(run,Long.valueOf(view.batchId()));
    }
    ExecuteInput confirmed(BatchView batch) { return new ExecuteInput(batch.previewToken(),true); }
    String path(Long run,String batchId) { return "/api/runs/"+run+"/image-batches/"+batchId; }
    void expectStatus(int expected,org.junit.jupiter.api.function.Executable action) {
        assertEquals(expected,assertThrows(ResponseStatusException.class,action).getStatusCode().value());
    }

    @Test void multipartHttpPreservesNestedPathsAndStringIdentifiers() throws Exception {
        Long run=workflow.create().getId();
        String content=mvc.perform(multipart("/api/runs/"+run+"/image-batches")
                .file(new MockMultipartFile("files","a.png","image/png",png(1)))
                .param("relativePaths","款式/二级目录/a.png").param("sourceRef","测试来源与许可")
                .param("authorizedBy","测试人员").param("authorized","true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.batchId").isString())
                .andExpect(jsonPath("$.data.images[0].relativePath").value("款式/二级目录/a.png"))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        String id=json.readTree(content).at("/data/batchId").asString();
        mvc.perform(post(path(run,id)+"/preview")).andExpect(status().isConflict());
        mvc.perform(post(path(run,id)+"/recognize")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.batch.images[0].features.callId").value("9007199254740993"));
        var batch=service.get(run,Long.valueOf(id));
        mvc.perform(get(batch.images().getFirst().previewUrl())).andExpect(status().isOk()).andExpect(content().bytes(png(1)));
        mvc.perform(get(path(workflow.create().getId(),id))).andExpect(status().isNotFound());
        mvc.perform(get(path(run,"999999"))).andExpect(status().isNotFound());
        assertEquals(1,service.list(run).size());
    }

    @Test void failedRecognitionRetriesOnlyFailedRecordsAndClarificationInvalidatesPreview() throws Exception {
        Long run=workflow.create().getId();
        var batch=upload(run,2);
        Long id=Long.valueOf(batch.batchId());
        when(ai.recognize(anyLong(),anyLong(),any(byte[].class),anyString()))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY,"外部模型失败"))
                .thenReturn(new ImageFeatures(1L,true,"SIDE","UPPER",false,false,List.of()));
        var first=service.recognize(run,id);
        assertEquals(1,first.failed()); assertEquals(1,first.newlyRecognized());
        var second=service.recognize(run,id);
        assertEquals(0,second.failed()); assertEquals(1,second.newlyRecognized()); assertEquals(1,second.reused());
        verify(ai,times(3)).recognize(anyLong(),anyLong(),any(byte[].class),anyString());
        var preview=service.preview(run,id);
        assertTrue(preview.mappings().stream().anyMatch(row -> row.category().equals("yc") && row.reason().contains("待澄清")));
        service.confirm(run,id,"COLOR_MEANING",new ConfirmInput("测试专用确认，优先侧面","测试业务代表",List.of("SIDE"),List.of()));
        expectStatus(409,() -> service.execute(run,id,confirmed(preview)));
        assertEquals(1,service.get(run,id).options().clarifications().size());
        assertNull(service.get(run,id).previewToken());
        var next=service.preview(run,id);
        assertNotEquals(preview.previewToken(),next.previewToken());
        expectStatus(403,() -> service.execute(run,id,new ExecuteInput(next.previewToken(),false)));
    }

    @Test void executeRetainsOriginalsAndIsIdempotent() throws Exception {
        Long run=workflow.create().getId();
        var batch=ready(run,5);
        Long id=Long.valueOf(batch.batchId());
        Map<Path,String> originals=new HashMap<>();
        for(var image : batch.images()) {
            Path file=service.content(run,id,Long.valueOf(image.imageId()));
            originals.put(file,ImageFiles.hash(file));
        }
        var first=service.execute(run,id,confirmed(batch));
        assertTrue(first.copied()>0); assertTrue(first.failures().isEmpty());
        for(var mapping : first.batch().mappings()) if(mapping.state().equals("COMPLETED")) {
            var original=batch.mappings().stream().filter(row -> row.mappingId().equals(mapping.mappingId())).findFirst().orElseThrow();
            assertTrue(mapping.reason().startsWith(original.reason()));
        }
        Map<Path,Long> times=new HashMap<>();
        try(var paths=Files.list(Path.of(batch.outputDir()))) { for(Path p : paths.toList()) times.put(p,Files.getLastModifiedTime(p).toMillis()); }
        var second=service.execute(run,id,confirmed(batch));
        assertEquals(0,second.copied()); assertEquals(first.copied(),second.alreadyCompleted());
        for(var item : times.entrySet()) assertEquals(item.getValue(),Files.getLastModifiedTime(item.getKey()).toMillis());
        for(var item : originals.entrySet()) assertEquals(item.getValue(),ImageFiles.hash(item.getKey()));
        expectStatus(409,() -> service.recognize(run,id));
        var clarified=service.confirm(run,id,"COLOR_MEANING",new ConfirmInput("测试专用补充解释，优先侧面","测试",List.of("SIDE"),List.of()));
        assertNull(clarified.previewToken());
        expectStatus(409,() -> service.execute(run,id,confirmed(batch)));
        var resumed=service.preview(run,id);
        assertEquals(first.copied(),resumed.counts().get("COMPLETED"));
        var color=service.execute(run,id,confirmed(resumed));
        assertEquals(1,color.copied());
        expectStatus(409,() -> service.confirm(run,id,"COLOR_MEANING",new ConfirmInput("再次修改","测试",List.of("SIDE"),List.of())));
    }

    @Test void conflictsBeforePreviewAndAfterPreviewNeverOverwrite() throws Exception {
        Long run=workflow.create().getId();
        var uploaded=upload(run,5);
        Long id=Long.valueOf(uploaded.batchId());
        service.recognize(run,id);
        Path output=Path.of(uploaded.outputDir()); Files.createDirectories(output);
        Path existing=output.resolve("YZ(1).JPG"); Files.writeString(existing,"hand-edited-existing-file");
        var preview=service.preview(run,id);
        assertEquals("CONFLICT",preview.mappings().stream().filter(m -> m.targetName().startsWith("yz(1)")).findFirst().orElseThrow().state());
        var late=preview.mappings().stream().filter(m -> m.state().equals("PREVIEW")).findFirst().orElseThrow();
        Path latePath=output.resolve(late.targetName()); Files.writeString(latePath,"late-created-file");
        var result=service.execute(run,id,confirmed(preview));
        assertTrue(result.conflicts()>=2);
        assertEquals("hand-edited-existing-file",Files.readString(existing));
        assertEquals("late-created-file",Files.readString(latePath));
    }

    @Test void databaseFailureAfterCopyRollsBackMappingAndCompensatesOwnedFile() throws Exception {
        Long run=workflow.create().getId();
        var batch=ready(run,5);
        Long id=Long.valueOf(batch.batchId());
        var target=batch.mappings().stream().filter(m -> m.state().equals("PREVIEW")).findFirst().orElseThrow();
        FailOnce.mappingId=Long.valueOf(target.mappingId());
        FailOnce.armed.set(true);
        db.execute("CREATE TRIGGER fail_image_once BEFORE UPDATE ON image_mapping FOR EACH ROW CALL 'org.example.fashion.image.ImageFlowTest$FailOnce'");
        try {
            var first=service.execute(run,id,confirmed(batch));
            assertFalse(first.failures().isEmpty());
            assertFalse(Files.exists(Path.of(batch.outputDir()).resolve(target.targetName())));
            assertEquals("PREVIEW",service.get(run,id).mappings().stream().filter(m -> m.mappingId().equals(target.mappingId())).findFirst().orElseThrow().state());
            var second=service.execute(run,id,confirmed(batch));
            assertEquals(1,second.copied(),json.writeValueAsString(second)); assertTrue(second.alreadyCompleted()>0); assertTrue(second.failures().isEmpty());
        } finally { db.execute("DROP TRIGGER fail_image_once"); }
    }

    public static class FailOnce implements org.h2.api.Trigger {
        static Long mappingId;
        static final AtomicBoolean armed=new AtomicBoolean();
        @Override public void fire(java.sql.Connection connection,Object[] oldRow,Object[] newRow) throws java.sql.SQLException {
            if(mappingId.equals(((Number)newRow[0]).longValue()) && "COMPLETED".equals(newRow[4]) && armed.compareAndSet(true,false))
                throw new java.sql.SQLException("Test-only database write failure");
        }
    }

    @Test void featureReviewPreservesActualModelResultAndInvalidatesOldPreview() throws Exception {
        Long run=workflow.create().getId();
        var batch=ready(run,1);
        Long id=Long.valueOf(batch.batchId());
        var image=batch.images().getFirst();
        var revised=service.review(run,id,Long.valueOf(image.imageId()),new ReviewInput(
                new FeatureValues(true,"FRONT","LOWER",false,false,List.of("手表")),"测试复核角色","测试用原图复核，下半身景别"));
        var feature=revised.images().getFirst().features();
        assertEquals("LOWER",feature.shotType());
        assertEquals(image.features().callId(),feature.callId());
        assertEquals("UPPER",feature.reviews().getFirst().before().shotType());
        assertEquals("LOWER",feature.reviews().getFirst().after().shotType());
        assertNull(revised.previewToken());
        assertTrue(revised.mappings().isEmpty());
        expectStatus(409,() -> service.execute(run,id,confirmed(batch)));
        var preview=service.preview(run,id);
        assertTrue(preview.mappings().stream().anyMatch(mapping -> mapping.targetName().equals("ya(3).png") && mapping.state().equals("PREVIEW")));
        verify(ai,times(1)).recognize(anyLong(),anyLong(),any(byte[].class),anyString());
    }

    @Test void responseReadFailureAfterImportCommitKeepsPersistedOriginals() throws Exception {
        Long run=workflow.create().getId();
        doThrow(new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"Test-only response read failure"))
                .when(service).get(eq(run),anyLong());
        expectStatus(500,() -> upload(run,1));
        doCallRealMethod().when(service).get(anyLong(),anyLong());
        var batches=service.list(run);
        assertEquals(1,batches.size());
        var saved=service.get(run,Long.valueOf(batches.getFirst().batchId()));
        assertEquals(1,saved.images().size());
        assertArrayEquals(png(1),Files.readAllBytes(service.content(run,Long.valueOf(saved.batchId()),Long.valueOf(saved.images().getFirst().imageId()))));
    }

    @Test void inFlightRecognitionBlocksConflictingActionsButAllowsReading() throws Exception {
        Long run=workflow.create().getId();
        var batch=upload(run,1);
        Long id=Long.valueOf(batch.batchId());
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        when(ai.recognize(anyLong(),anyLong(),any(byte[].class),anyString())).thenAnswer(invocation -> {
            entered.countDown(); assertTrue(release.await(10,TimeUnit.SECONDS));
            return new ImageFeatures(1L,true,"FRONT","UPPER",false,false,List.of());
        });
        try(var executor=Executors.newSingleThreadExecutor()) {
            Future<RecognitionResult> running=executor.submit(() -> service.recognize(run,id));
            try {
                assertTrue(entered.await(5,TimeUnit.SECONDS));
                assertEquals("RECOGNIZING",service.get(run,id).stage());
                expectStatus(409,() -> service.preview(run,id));
                expectStatus(409,() -> service.recognize(run,id));
                expectStatus(409,() -> service.confirm(run,id,"COLOR_MEANING",new ConfirmInput("测试","测试",List.of("SIDE"),List.of())));
            } finally { release.countDown(); }
            assertEquals(1,running.get(5,TimeUnit.SECONDS).newlyRecognized());
        }
    }

    @Test void invalidPathsAndUnauthorizedImportLeaveNoBatchRecords() throws Exception {
        Long run=workflow.create().getId();
        var file=new MockMultipartFile("files","a.png","image/png",png(1));
        for(String path : List.of("../outside.png","C:/outside.png","folder/CON.png","/absolute.png","a/../b.png"))
            expectStatus(400,() -> service.upload(run,List.of(file),List.of(path),"测试来源","测试",true,null));
        expectStatus(403,() -> service.upload(run,List.of(file),List.of("a.png"),"测试来源","测试",false,null));
        expectStatus(400,() -> service.upload(run,List.of(file,file),List.of("A.png","a.png"),"测试来源","测试",true,null));
        expectStatus(400,() -> service.upload(run,List.of(file),List.of("a.jpg"),"测试来源","测试",true,null));
        assertTrue(service.list(run).isEmpty());
    }

    @Test void subdirectoryPosterSkipsEntireGroupWithoutCallingModelForNamedFile() throws Exception {
        Long run=workflow.create().getId();
        var batch=service.upload(run,List.of(new MockMultipartFile("files","ya(1).png","image/png",png(1))),
                List.of("product/sub/ya(1).png"),"测试来源","测试",true,null);
        Long id=Long.valueOf(batch.batchId());
        service.recognize(run,id);
        verifyNoInteractions(ai);
        var preview=service.preview(run,id);
        assertEquals(3,preview.mappings().stream().filter(m -> m.category().equals("ya") && m.state().equals("SKIPPED")).count());
        assertTrue(preview.notices().stream().anyMatch(n -> n.contains("专项规则")));
    }

    @Test void changedSourceIsNotCopiedAndChangedCompletedOutputIsNotRebuilt() throws Exception {
        Long run=workflow.create().getId();
        var batch=ready(run,5);
        Long id=Long.valueOf(batch.batchId());
        var first=batch.mappings().stream().filter(m -> m.state().equals("PREVIEW")).findFirst().orElseThrow();
        Path source=service.content(run,id,Long.valueOf(first.imageId()));
        Files.writeString(source,"changed-source");
        var output=service.execute(run,id,confirmed(batch));
        assertFalse(output.failures().isEmpty());
        assertFalse(Files.exists(Path.of(batch.outputDir()).resolve(first.targetName())));
        var completed=output.batch().mappings().stream().filter(m -> m.state().equals("COMPLETED")).findFirst().orElseThrow();
        Path target=Path.of(batch.outputDir()).resolve(completed.targetName());
        Files.writeString(target,"manually-edited-output");
        var repeated=service.execute(run,id,confirmed(batch));
        assertTrue(repeated.conflicts()>0);
        assertEquals("manually-edited-output",Files.readString(target));
        assertTrue(service.preview(run,id).mappings().stream().anyMatch(m -> m.mappingId().equals(completed.mappingId()) && m.state().equals("CONFLICT")));
    }
}
