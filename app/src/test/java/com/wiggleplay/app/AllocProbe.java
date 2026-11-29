package com.wiggleplay.app;

/** Bytes allocated by the current thread, read by reflection so that the tests also compile where java.lang.management is missing. */
public final class AllocProbe {
    private AllocProbe() { }

    /** @return bytes allocated so far by this thread, or -1 when the JVM cannot tell */
    public static long bytes() {
        try {
            Class<?> mf = Class.forName("java.lang.management.ManagementFactory");
            Object mx = mf.getMethod("getThreadMXBean").invoke(null);
            java.lang.reflect.Method m = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", long.class);
            m.setAccessible(true);
            return (Long) m.invoke(mx, Thread.currentThread().getId());
        } catch (Throwable t) {
            return -1L;
        }
    }
}
