package com.winggo.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winggo.common.*;
import com.winggo.security.RequireRole;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static com.winggo.common.UserContext.requireUser;

@RestController
@RequestMapping("/v1")
@RequiredArgsConstructor
public class AssistantController {
    private final ConversationStore store;
    private final HelpDesk help;
    private final DeepSeek cloud;
    private final ObjectMapper json;

    public record Question(@NotNull UUID conversationId, @NotNull UUID requestId,
                           @NotBlank @Size(max=1000) String message, @Positive Long orderId, boolean allowCloud) {}
    record Reply(String text, List<HelpDesk.Card> cards, String state) {}

    @GetMapping("/ai/status") public Result<?> status() { return Result.success(Map.of("available",cloud.enabled())); }
    @GetMapping("/ai/suggestions") public Result<?> suggestions() { return Result.success(help.suggestions(requireUser())); }
    @GetMapping("/ai/conversations") public Result<?> list() { return Result.success(store.list(requireUser())); }
    @PostMapping("/ai/conversations") public Result<?> create() { return Result.success(Map.of("id",store.create(requireUser()))); }
    @GetMapping("/ai/conversations/{id}/messages")
    public Result<?> messages(@PathVariable UUID id) { return Result.success(store.messages(requireUser(),id.toString())); }
    @DeleteMapping("/ai/conversations/{id}")
    public Result<?> remove(@PathVariable UUID id) {
        store.remove(requireUser(),id.toString());
        return Result.success();
    }
    @GetMapping("/admin/ai/usage") @RequireRole("ADMIN")
    public Result<?> usage() { return Result.success(store.usage()); }

    @PostMapping("/ai/chat")
    public Result<?> chat(@RequestBody @Valid Question q) throws IOException {
        return Result.success(answer(q,(event,value) -> {}));
    }

    @PostMapping("/ai/chat/stream")
    public void stream(@RequestBody @Valid Question q, HttpServletResponse response) {
        response.setContentType("text/event-stream;charset=UTF-8");
        response.setHeader("Cache-Control","no-cache, no-transform");
        response.setHeader("X-Accel-Buffering","no");
        DeepSeek.Sink sink = (event,data) -> {
            var out = response.getOutputStream();
            out.write(("event: " + event + "\ndata: " + json.writeValueAsString(data) + "\n\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        };
        try {
            var reply = answer(q,sink);
            sink.send("done",reply);
        } catch (IOException disconnected) {
            // Upstream reader has already been cancelled.
        } catch (RuntimeException ex) {
            try { sink.send("error",ex instanceof BusinessException ? ex.getMessage() : "暂时无法查询，请稍后重试"); }
            catch (IOException ignored) { /* client closed */ }
        }
    }

    private Reply answer(Question q, DeepSeek.Sink sink) throws IOException {
        var user = requireUser();
        String id = q.conversationId().toString(), request = q.requestId().toString();
        String question = q.message().strip();
        boolean sensitive = DeepSeek.sensitive(question);
        long start = System.nanoTime();
        store.begin(user,id,request);
        String state = "FAILED", text = "", cards = "[]";
        Integer tokens = null;
        try {
            var local = help.resolve(user,question,q.orderId());
            List<HelpDesk.Card> items = List.of();
            if (local != null) {
                text = local.text();
                items = local.cards();
                cards = json.writeValueAsString(items);
                state = "LOCAL";
            } else if (sensitive || !q.allowCloud() || !cloud.enabled()) {
                state = "LOCAL";
                text = sensitive ? "为保护隐私，这条消息仅在本地处理。请移除个人资料、账号和凭据后再问。"
                        : user.isMerchant() && question.contains("介绍") ? "请提供菜名与已核实的口味。介绍可按「菜名、口感、规格、过敏原提示」组织，未确认的配料或功效请勿填写。"
                        : "当前为本地帮助模式。试试问「" + help.suggestions(user).get(0) + "」，或从上方切换到可用的 AI 服务。";
            } else {
                sink.send("status","正在整理回答");
                var result = cloud.generate(user.getUserId(),user.getRole(),store.context(user,id,cloud.historyLimit),question,sink);
                state = result.state();
                text = result.text();
                tokens = result.tokens();
            }
            if (!state.equals("CLOUD")) sink.send("delta", text);
            for (var card : items) sink.send("card",card);
            return new Reply(text,items,state);
        } catch (IOException disconnected) {
            state = "CANCELLED";
            throw disconnected;
        } finally {
            store.finish(user,id,request,sensitive ? "本地隐私咨询" : question,text,cards,state,tokens,(System.nanoTime()-start)/1_000_000);
        }
    }
}
