package com.example.aftersales;

import io.agentscope.core.ReActAgent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;

import java.time.Duration;
import java.util.List;

/** 用一条消息验证 AgentScope 与 DeepSeek API 是否连通。 */
public class DeepSeekHello {

    public static void main(String[] args) {
        if (System.getenv("DEEPSEEK_API_KEY") == null
                || System.getenv("DEEPSEEK_API_KEY").isBlank()) {
            System.err.println("请先在 IDEA 运行配置中设置 DEEPSEEK_API_KEY。\n不要把 Key 写进代码或提交到 Git。");
            return;
        }

        Msg question = Msg.builder()
                .role(MsgRole.USER)
                .textContent("你好，请用一句话介绍你自己。")
                .build();

        try (ReActAgent agent = ReActAgent.builder()
                .name("deepseek-hello")
                .sysPrompt("你是一个简洁的中文助手。")
                .model("deepseek:deepseek-flash")
                .build()) {
            Msg answer = agent.call(List.of(question)).block(Duration.ofSeconds(60));
            System.out.println(answer == null ? "模型没有返回内容。" : answer.getTextContent());
        }
    }
}
