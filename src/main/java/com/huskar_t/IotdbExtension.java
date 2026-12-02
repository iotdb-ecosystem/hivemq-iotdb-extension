package com.huskar_t;

import com.hivemq.extension.sdk.api.ExtensionMain;
import com.hivemq.extension.sdk.api.annotations.NotNull;
import com.hivemq.extension.sdk.api.parameter.ExtensionInformation;
import com.hivemq.extension.sdk.api.parameter.ExtensionStartInput;
import com.hivemq.extension.sdk.api.parameter.ExtensionStartOutput;
import com.hivemq.extension.sdk.api.parameter.ExtensionStopInput;
import com.hivemq.extension.sdk.api.parameter.ExtensionStopOutput;
import com.hivemq.extension.sdk.api.services.Services;
import com.hivemq.extension.sdk.api.services.intializer.InitializerRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;

public final class IotdbExtension implements ExtensionMain {
    private static final Logger log = LoggerFactory.getLogger(IotdbExtension.class);
    private volatile Iotdb writer;

    @Override
    public void extensionStart(
            final @NotNull ExtensionStartInput input,
            final @NotNull ExtensionStartOutput output) {
        try {
            File extensionHome = input.getExtensionInformation().getExtensionHomeFolder();
            Iotdb candidate = new Iotdb(new File(extensionHome, "iotdb.xml"));
            if (!candidate.connect()) {
                candidate.close();
                throw new IllegalStateException("Unable to initialize the IoTDB REST writer");
            }
            writer = candidate;
            IotdbInterceptor interceptor = new IotdbInterceptor(candidate);
            InitializerRegistry registry = Services.initializerRegistry();
            registry.setClientInitializer((initializerInput, clientContext) ->
                    clientContext.addPublishInboundInterceptor(interceptor));

            ExtensionInformation info = input.getExtensionInformation();
            log.info("Started {}:{} with IoTDB storage", info.getName(), info.getVersion());
        } catch (Exception e) {
            closeWriter();
            log.error("Unable to start IoTDB storage extension", e);
            output.preventExtensionStartup("IoTDB storage initialization failed: " + e.getMessage());
        }
    }

    @Override
    public void extensionStop(
            final @NotNull ExtensionStopInput input,
            final @NotNull ExtensionStopOutput output) {
        ExtensionInformation info = input.getExtensionInformation();
        log.info("Stopped {}:{}", info.getName(), info.getVersion());
        closeWriter();
    }

    private void closeWriter() {
        Iotdb current = writer;
        writer = null;
        if (current != null) {
            try {
                current.close();
            } catch (Exception e) {
                log.warn("Unable to close IoTDB writer cleanly", e);
            }
        }
    }
}
