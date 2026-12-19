package org.aichazeroual.aiagent.credit;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.function.Supplier;

/**
 * MCP client of the bot towards credit-service. It is a separate connection from the one that gives the tools of
 * customer-service and ebank-service to the language model: the tools of the bot are called by code only.
 *
 * <p>Every request carries the access token of the bot (role BOT). The connection is opened when first needed and
 * opened again once if it fails (credit-service restarted, session lost).
 */
@Component
public class CreditMcpClient implements CreditGateway {
    private static final Logger log = LoggerFactory.getLogger(CreditMcpClient.class);

    private final Supplier<ToolCaller> connector;
    private final JsonMapper json;
    private ToolCaller connection;

    @Autowired
    public CreditMcpClient(BotTokenProvider tokens, JsonMapper json,
                           @Value("${credit.mcp.url}") String url,
                           @Value("${credit.mcp.endpoint:/mcp}") String endpoint) {
        this(() -> connect(url, endpoint, tokens), json);
    }

    /** For the tests: the connection is provided. */
    CreditMcpClient(Supplier<ToolCaller> connector, JsonMapper json) {
        this.connector = connector;
        this.json = json;
    }

    @Override
    public LinkResult linkTelegramAccount(long telegramUserId, String code) {
        return read(call("linkTelegramAccount", Map.of("telegramUserId", telegramUserId, "code", code)), LinkResult.class);
    }

    @Override
    public LinkStatus telegramLinkStatus(long telegramUserId) {
        return read(call("telegramLinkStatus", Map.of("telegramUserId", telegramUserId)), LinkStatus.class);
    }

    /** Safe to repeat after a failure: the confirmation id makes credit-service file one request only. */
    @Override
    public SubmitResult submitCreditRequest(long telegramUserId, BigDecimal amount, int durationMonths, String confirmationId) {
        return read(call("submitCreditRequest", Map.of("telegramUserId", telegramUserId, "amount", amount,
                "durationMonths", durationMonths, "confirmationId", confirmationId)), SubmitResult.class);
    }

    @Override
    public MyRequestsResult myCreditRequests(long telegramUserId) {
        return read(call("getMyCreditRequests", Map.of("telegramUserId", telegramUserId)), MyRequestsResult.class);
    }

    @Override
    public MyRequestResult myCreditRequest(long telegramUserId, String reference) {
        return read(call("getMyCreditRequest", Map.of("telegramUserId", telegramUserId, "reference", reference)), MyRequestResult.class);
    }

    private <T> T read(String answer, Class<T> type) {
        try {
            return json.readValue(answer, type);
        } catch (RuntimeException e) {
            throw new CreditServiceUnavailableException("Unreadable answer of credit-service", e);
        }
    }

    private synchronized String call(String tool, Map<String, Object> arguments) {
        RuntimeException failure = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                if (connection == null) {
                    connection = connector.get();
                }
                return connection.call(tool, arguments);
            } catch (Exception e) {
                failure = new CreditServiceUnavailableException("credit-service is not available (" + e.getClass().getSimpleName() + ")", e);
                log.warn("MCP call {} failed (attempt {}): {}", tool, attempt, e.toString());
                closeQuietly();   // the next attempt opens a fresh connection
            }
        }
        throw failure;
    }

    private void closeQuietly() {
        if (connection != null) {
            try {
                connection.close();
            } catch (RuntimeException ignored) {
                // already broken
            }
            connection = null;
        }
    }

    private static ToolCaller connect(String url, String endpoint, BotTokenProvider tokens) {
        HttpClientStreamableHttpTransport transport = HttpClientStreamableHttpTransport.builder(url)
                .endpoint(endpoint)
                // a fresh token (cached by the provider) on every request
                .httpRequestCustomizer((request, method, uri, body, context) ->
                        request.header("Authorization", "Bearer " + tokens.token()))
                .build();
        McpSyncClient client = McpClient.sync(transport)
                .requestTimeout(Duration.ofSeconds(15))
                .initializationTimeout(Duration.ofSeconds(15))
                .build();
        client.initialize();
        return new ToolCaller() {
            @Override
            public String call(String tool, Map<String, Object> arguments) {
                McpSchema.CallToolResult result = client.callTool(new McpSchema.CallToolRequest(tool, arguments));
                String text = result.content().stream()
                        .filter(McpSchema.TextContent.class::isInstance)
                        .map(c -> ((McpSchema.TextContent) c).text())
                        .findFirst().orElse("");
                if (Boolean.TRUE.equals(result.isError())) {
                    throw new IllegalStateException("The tool " + tool + " answered with an error");
                }
                return text;
            }

            @Override
            public void close() {
                client.closeGracefully();
            }
        };
    }
}
