package com.minecraftcitiesnetwork.directions.drive;

import java.io.Reader;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class RoadNetworkReaderTest {
    private static final String NODES = "\"nodes\":[[1,0,64,0],[2,100,64,0]]";
    private static final String ROAD = """
            {"id":7,"from":1,"to":2,"oneway":true,"width":8,"kind":"highway","roundabout":false,"guessed":true,
             "points":[[0,64,0],[100,64,0]],"name":"ignored"}""";

    private static RoadNetwork read(String json) throws RoadNetworkReader.RoadFileException {
        return RoadNetworkReader.read(new StringReader(json));
    }

    private static String file(String road) { return "{\"version\":1," + NODES + ",\"roads\":[" + road + "]}"; }

    private static void rejects(String json, String reason) {
        var e = Assertions.assertThrows(RoadNetworkReader.RoadFileException.class, () -> read(json));
        Assertions.assertTrue(e.getMessage().contains(reason), e.getMessage());
    }

    @Test
    void readsEveryFieldAndIgnoresUnknownOnes() throws Exception {
        Road road = read(file(ROAD)).roads().getFirst();
        Assertions.assertEquals(7, road.id());
        Assertions.assertTrue(road.oneway() && road.highway() && road.guessed());
        Assertions.assertEquals(8, road.width());
        Assertions.assertEquals(100, road.line().length(), 1e-9);
    }

    @Test
    void aRoadIsOpenUnlessItSaysClosed() throws Exception {
        Assertions.assertFalse(read(file(ROAD)).roads().getFirst().closed());
        Assertions.assertTrue(read(file(ROAD.replace("\"name\"", "\"closed\":true,\"name\""))).roads().getFirst().closed());
        rejects(file(ROAD.replace("\"name\"", "\"closed\":1,\"name\"")), "road 7: no closed");
    }

    @Test
    void eachDirectionsLaneIsReadWhereItWasMeasured() throws Exception {
        Assertions.assertNull(read(file(ROAD)).roads().getFirst().lanes());
        Road road = read(file(ROAD.replace("\"name\"", "\"lanes\":[2,-1.5],\"name\""))).roads().getFirst();
        Assertions.assertEquals(new Road.Lanes(2, -1.5), road.lanes());
        rejects(file(ROAD.replace("\"name\"", "\"lanes\":[2],\"name\"")), "road 7: bad lanes");
        rejects(file(ROAD.replace("\"name\"", "\"lanes\":[2,\"x\"],\"name\"")), "road 7: bad lanes");
    }

    @Test
    void unmeasuredWidthReadsAsSix() throws Exception {
        Assertions.assertEquals(6, read(file(ROAD.replace("\"width\":8", "\"width\":0"))).roads().getFirst().width());
    }

    @Test
    void unknownVersion() { rejects(file(ROAD).replace("\"version\":1", "\"version\":2"), "version 2"); }
    @Test
    void noRoads() { rejects(file(""), "no roads"); }
    @Test
    void unknownNode() { rejects(file(ROAD.replace("\"to\":2", "\"to\":9")), "road 7: no node 9"); }
    @Test
    void onePoint() { rejects(file(ROAD.replace(",[100,64,0]]", "]")), "road 7: fewer than two points"); }
    @Test
    void missingNumber() { rejects(file(ROAD.replace("\"width\":8,", "")), "road 7: no width"); }
    @Test
    void notFinite() { rejects(file(ROAD.replace("[100,64,0]", "[1e999,64,0]")), "road 7: bad point"); }
    @Test
    void shortPoint() { rejects(file(ROAD.replace("[100,64,0]", "[100,64]")), "road 7: bad point"); }
    @Test
    void unknownKind() { rejects(file(ROAD.replace("highway", "canal")), "road 7: unknown kind canal"); }
    @Test
    void sameIdTwice() { rejects(file(ROAD + "," + ROAD), "road 7: id used twice"); }
    @Test
    void truncated() { rejects(file(ROAD).substring(0, 60), "not valid JSON"); }
    @Test
    void empty() { rejects("", "not valid JSON"); }

    @Test
    void reveilleLoads() throws Exception {
        try (Reader in = Files.newBufferedReader(Path.of("road-network/Reveille.json"))) {
            Assertions.assertEquals(1390, RoadNetworkReader.read(in).roads().size());
        }
    }
}
