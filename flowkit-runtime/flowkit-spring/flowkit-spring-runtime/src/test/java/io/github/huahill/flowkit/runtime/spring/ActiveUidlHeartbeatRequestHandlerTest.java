package io.github.huahill.flowkit.runtime.spring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.internal.UIInternals;
import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.VaadinRequest;
import com.vaadin.flow.server.VaadinResponse;
import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.shared.ApplicationConstants;
import io.github.huahill.flowkit.runtime.web.ActiveUidlHeartbeatRequestHandler;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ActiveUidlHeartbeatRequestHandlerTest {

    @Test
    void refreshesLastHeartbeatTimestampForActiveOpenUiAndContinuesChain() {
        long now = 1_800_000_000_000L;
        var handler = new ActiveUidlHeartbeatRequestHandler(Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC));
        var request = mock(VaadinRequest.class);
        when(request.getParameter(ApplicationConstants.REQUEST_TYPE_PARAMETER)).thenReturn("uidl");
        var response = mock(VaadinResponse.class);
        var session = mock(VaadinSession.class);
        var service = mock(VaadinService.class);
        var ui = new UI();
        ui.getInternals().setLastHeartbeatTimestamp(now - 3_600_000L);
        when(session.getService()).thenReturn(service);
        when(service.findUI(request)).thenReturn(ui);

        assertThat(handler.canHandleRequest(request)).isTrue();
        boolean handled = handler.synchronizedHandleRequest(session, request, response);

        assertThat(handled).isFalse();
        assertThat(ui.getInternals().getLastHeartbeatTimestamp()).isEqualTo(now);
    }

    @Test
    void doesNotRefreshClosingUiAndIgnoresNonUidlRequests() {
        long initial = 1_700_000_000_000L;
        long now = initial + 3_600_000L;
        var handler = new ActiveUidlHeartbeatRequestHandler(Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC));

        var heartbeatReq = mock(VaadinRequest.class);
        when(heartbeatReq.getParameter(ApplicationConstants.REQUEST_TYPE_PARAMETER)).thenReturn("heartbeat");
        assertThat(handler.canHandleRequest(heartbeatReq)).isFalse();

        var initReq = mock(VaadinRequest.class);
        when(initReq.getParameter(ApplicationConstants.REQUEST_TYPE_PARAMETER)).thenReturn("init");
        assertThat(handler.canHandleRequest(initReq)).isFalse();

        var uidlReq = mock(VaadinRequest.class);
        when(uidlReq.getParameter(ApplicationConstants.REQUEST_TYPE_PARAMETER)).thenReturn("uidl");
        var session = mock(VaadinSession.class);
        var service = mock(VaadinService.class);
        var closingUi = mock(UI.class);
        var internals = mock(UIInternals.class);
        when(closingUi.isClosing()).thenReturn(true);
        when(closingUi.getInternals()).thenReturn(internals);
        when(session.getService()).thenReturn(service);
        when(service.findUI(uidlReq)).thenReturn(closingUi);

        assertThat(handler.synchronizedHandleRequest(session, uidlReq, mock(VaadinResponse.class))).isFalse();
        assertThat(internals.getLastHeartbeatTimestamp()).isZero();
    }

    @Test
    void autoConfigurationRegistersServiceInitListener() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(FlowRuntimeAutoConfiguration.class))
                .run(context -> {
                    var listener = context.getBean("flowkitActiveUidlHeartbeatListener", VaadinServiceInitListener.class);
                    var event = mock(ServiceInitEvent.class);
                    listener.serviceInit(event);
                    verify(event).addRequestHandler(org.mockito.ArgumentMatchers.any(ActiveUidlHeartbeatRequestHandler.class));
                });
    }
}
