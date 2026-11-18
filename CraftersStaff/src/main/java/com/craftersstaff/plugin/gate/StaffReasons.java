package com.craftersstaff.plugin.gate;

/**
 * Diagnostic codes the core returns on a decision.
 *
 * <p>They mirror {@code gate_protocol::staff_mode::reason}. Java reads them only to tell apart two
 * verdicts that need different handling - the silent chest rule cancels the event <em>and</em> asks
 * Java to open the container - never to re-decide anything.</p>
 */
public final class StaffReasons {

    /** The container must be opened by the satellite, without sound or animation. */
    public static final String CHEST_SILENT = "staff.mode.chest_silent";
    /** The subject is not on duty, so the rule did not apply. */
    public static final String NOT_ACTIVE = "staff.mode.not_active";
    /** The command was allowed because of {@code craftersstaff.bypass.whitelist}. */
    public static final String BYPASSED = "staff.mode.whitelist_bypassed";

    private StaffReasons() {
        throw new AssertionError("No instances.");
    }
}
