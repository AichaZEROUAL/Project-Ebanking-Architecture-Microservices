package org.aichazeroual.aiagent.credit;

import java.util.Map;

/** One open MCP connection to credit-service: calls a tool and returns the text of its answer (JSON). */
interface ToolCaller extends AutoCloseable {
    String call(String tool, Map<String, Object> arguments) throws Exception;

    @Override
    void close();
}
