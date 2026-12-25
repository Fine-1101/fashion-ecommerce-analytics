package org.example.fashion.copywriting;

import com.microsoft.playwright.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.util.Map;

@Service
@RequiredArgsConstructor
class FormSubmission {
    private final CopywritingBatches batches;
    private final CopywritingRows rows;
    @Value("${fashion.copywriting.form-url:http://127.0.0.1:5173/test-form}") private String formUrl;
    @Value("${fashion.copywriting.browser-channel:auto}") private String channel;

    public void submit(long run, long batch, boolean retry) {
        var pending = batches.lines(run, batch).stream()
                .filter(r -> "PASS".equals(r.checkState()) && r.authorizedAt() != null)
                .filter(r -> (retry ? "FAILED" : "PENDING").equals(r.submitState())).toList();
        if (pending.isEmpty()) return;
        String browserChannel = channel;
        if ("auto".equals(channel)) {
            browserChannel = System.getProperty("os.name", "").startsWith("Windows") ? "msedge" : "";
        }
        var driver = new Playwright.CreateOptions();
        if (!browserChannel.isBlank()) driver.setEnv(Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1"));
        try (var playwright = Playwright.create(driver)) {
            var options = new BrowserType.LaunchOptions().setHeadless(true);
            if (!browserChannel.isBlank()) options.setChannel(browserChannel);
            try (var browser = playwright.chromium().launch(options)) {
                var page = browser.newPage();
                page.setDefaultTimeout(8000);
                for (var row : pending) {
                    try {
                        page.navigate(formUrl + "?runId=" + run + "&batchId=" + batch);
                        page.getByLabel("原行编号").fill(row.id());
                        page.getByLabel("商品文案", new Page.GetByLabelOptions().setExact(true)).fill(row.generatedText());
                        page.getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
                                new Page.GetByRoleOptions().setName("提交")).click();
                        page.locator("[data-receipt-id], [data-submit-error]").first().waitFor();
                        if (page.locator("[data-receipt-id]").count() == 0) {
                            rows.recordFailure(run, batch, row, "测试表单未接受文案，请核对授权及后端连接");
                        }
                    } catch (PlaywrightException e) {
                        rows.recordFailure(run, batch, row, "未读取到表单回执，请检查测试页地址、服务和连接");
                    }
                }
            }
        } catch (PlaywrightException e) {
            for (var row : pending) rows.recordFailure(run, batch, row, "自动填报浏览器未就绪，请检查 Playwright 浏览器安装或通道");
        }
    }
}
