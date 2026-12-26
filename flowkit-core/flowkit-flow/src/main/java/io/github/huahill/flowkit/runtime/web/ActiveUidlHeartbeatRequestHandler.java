package io.github.huahill.flowkit.runtime.web;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.SynchronizedRequestHandler;
import com.vaadin.flow.server.VaadinRequest;
import com.vaadin.flow.server.VaadinResponse;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.shared.ApplicationConstants;
import java.time.Clock;
import java.util.Objects;

/**
 * Refreshes the target UI's {@code lastHeartbeatTimestamp} on active Vaadin UIDL requests
 * ({@code v-r=uidl}) before {@code UidlRequestHandler} runs.
 *
 * <p>Vaadin's built-in {@code UidlRequestHandler} updates the session's last request timestamp
 * but leaves {@code UIInternals.lastHeartbeatTimestamp} unchanged. When a browser tab sleeps or
 * has background timers throttled past {@code 3.1 * heartbeatInterval} (about 15.5 minutes by
 * default), the first UIDL request on wakeup can arrive before the next {@code v-r=heartbeat};
 * without refreshing the live UI's heartbeat timestamp, {@code VaadinService.cleanupSession}
 * closes that active UI at the end of the very request it just served.</p>
 *
 * <p>This handler touches only the specific non-closing UI addressed by the incoming UIDL request
 * and always returns {@code false} so normal UIDL processing continues unchanged. Abandoned or
 * closed tabs remain subject to Vaadin's standard heartbeat expiration.</p>
 */
public final class ActiveUidlHeartbeatRequestHandler extends SynchronizedRequestHandler {
    private static final String REQUEST_TYPE_UIDL = "uidl";

    private final Clock clock;

    public ActiveUidlHeartbeatRequestHandler() {
        this(Clock.systemUTC());
    }

    public ActiveUidlHeartbeatRequestHandler(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public boolean canHandleRequest(VaadinRequest request) {
        return request != null
                && REQUEST_TYPE_UIDL.equals(request.getParameter(ApplicationConstants.REQUEST_TYPE_PARAMETER));
    }

    @Override
    public boolean synchronizedHandleRequest(VaadinSession session,
                                             VaadinRequest request,
                                             VaadinResponse response) {
        if (session != null && session.getService() != null) {
            UI ui = session.getService().findUI(request);
            if (ui != null && !ui.isClosing()) {
                ui.getInternals().setLastHeartbeatTimestamp(clock.millis());
            }
        }
        return false;
    }
}
