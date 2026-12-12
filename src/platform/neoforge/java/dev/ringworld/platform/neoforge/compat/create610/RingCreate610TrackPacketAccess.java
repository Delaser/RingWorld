package dev.ringworld.platform.neoforge.compat.create610;

import dev.ringworld.world.RingTrackCompatibilitySchema;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackPacketFreezeState.Snapshot;
import java.util.List;

/** Atomic RingWorld schema and directed-edge winding extension for one Create graph packet. */
public interface RingCreate610TrackPacketAccess {
    record DirectedEdgeWire(int fromNetId, int toNetId, int xWindingLaps) { }

    RingTrackCompatibilitySchema ringworld$packetTrackSchema();

    List<DirectedEdgeWire> ringworld$packetDirectedEdges();

    void ringworld$freezeDirectedEdges(TrackGraph exactOwnerOrNull);

    void ringworld$captureIncrementalDirectedEdge(
            Object encodedEntry, TrackGraph graph, TrackNode from, TrackNode to, TrackEdge edge);

    void ringworld$freezeCapturedDirectedEdges();

    Snapshot ringworld$packetFreezeSnapshotOrNull();

    boolean ringworld$packetFullWipe();

    boolean ringworld$packetDeletesGraph();

    void ringworld$validatePacketShape();

    void ringworld$validatePacketAgainstExistingGraph(TrackGraph existingGraph);
}
