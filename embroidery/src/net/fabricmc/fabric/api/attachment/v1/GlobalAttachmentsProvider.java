package net.fabricmc.fabric.api.attachment.v1;

import io.github.hronosin.miracle.embroidery.Pockets;

/** The server and the levels give the world's {@link GlobalAttachments} (Embroidery makes them), as Fabric API's. */
public interface GlobalAttachmentsProvider {

    default GlobalAttachments globalAttachments() {
        return Pockets.globalOf(this);
    }
}
