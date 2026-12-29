package nhcm.jvmrtdp.agent;

import java.lang.instrument.Instrumentation;

public final class JVMRTDPAgent {
    private JVMRTDPAgent() {}

    /** Standard java.lang.instrument entry point. The JDK enforces the target's attach policy. */
    public static void agentmain(String options, Instrumentation instrumentation) {
        bootstrap(options);
    }

    public static void bootstrap(String options) {
        AgentRuntime.start(options);
    }
}
