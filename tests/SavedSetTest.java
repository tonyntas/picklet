package uk.glimpse.viewer;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public final class SavedSetTest {
    public static void main(String[] arguments) throws Exception {
        addingTheSameItemTwiceKeepsOneEntry();
        onlyRememberedEntriesSurviveAReload();
        aVisitOnlyEntryAddedAgainFromThePickerIsRemembered();
        positionReloadsAndClampsToRememberedEntries();
        controlCharactersInNamesBecomeSpaces();
        aMissingFileLoadsAsMissing();
        anUnknownHeaderIsUnreadable();
        invalidTextIsUnreadable();
        aBadPositionOrEntryLineIsSkipped();
        aSavedSetLoadsAsLoaded();
        clearingReturnsRememberedItemsAndLeavesTheFile();
        loneSurrogatesInNamesAreReplaced();
        loadingManyEntriesIsLinear();
        removingABatchReturnsItsRememberedItemsAndClampsThePosition();
        reconcilingDropsItemsWithoutAccess();
        serialisedLinesMatchWhatWriteStores();
        aCopyChangesIndependently();
        System.out.println("SavedSet PASS");
    }

    private static void addingTheSameItemTwiceKeepsOneEntry() throws IOException {
        SavedSet set=SavedSet.load(temporaryFile());
        check(set.add("content://a/1","one.jpg","image/jpeg",true)==1,"first add counts");
        check(set.add("content://a/1","one.jpg","image/jpeg",true)==0,"duplicate add is skipped");
        check(set.size()==1,"duplicate leaves one entry");
    }

    private static void onlyRememberedEntriesSurviveAReload() throws IOException {
        File file=temporaryFile();
        SavedSet set=SavedSet.load(file);
        set.add("content://a/1","one.jpg","image/jpeg",true);
        set.add("content://shared/2","two.jpg","image/jpeg",false);
        set.add("content://a/3","three.mp4","video/mp4",true);
        check(set.visitOnlyCount()==1,"one visit-only entry before saving");
        SavedSet.write(set.file(),set.serialise());
        SavedSet reloaded=SavedSet.load(file);
        List<SavedSet.Entry> entries=reloaded.entries();
        check(entries.size()==2,"visit-only entry is not saved");
        check(entries.get(0).uri.equals("content://a/1") && entries.get(1).uri.equals("content://a/3"),"order is kept");
        check(entries.get(1).name.equals("three.mp4") && entries.get(1).mime.equals("video/mp4"),"name and type are kept");
        check(entries.get(0).remembered && reloaded.visitOnlyCount()==0,"reloaded entries are remembered");
    }

    private static void aVisitOnlyEntryAddedAgainFromThePickerIsRemembered() throws IOException {
        File file=temporaryFile();
        SavedSet set=SavedSet.load(file);
        set.add("content://a/1","one.jpg","image/jpeg",false);
        check(set.add("content://a/1","one.jpg","image/jpeg",true)==0,"upgrade is not a new item");
        SavedSet.write(set.file(),set.serialise());
        check(SavedSet.load(file).size()==1,"upgraded entry survives a reload");
    }

    private static void positionReloadsAndClampsToRememberedEntries() throws IOException {
        File file=temporaryFile();
        SavedSet set=SavedSet.load(file);
        for(int i=0;i<10;i++) set.add("content://a/"+i,"","image/jpeg",true);
        for(int i=0;i<5;i++) set.add("content://shared/"+i,"","image/jpeg",false);
        set.position(7);
        SavedSet.write(set.file(),set.serialise());
        check(SavedSet.load(file).position()==7,"position within remembered entries reloads");
        set.position(12);
        SavedSet.write(set.file(),set.serialise());
        check(SavedSet.load(file).position()==9,"position beyond remembered entries clamps to the last");
        check(SavedSet.load(temporaryFile()).position()==0,"empty set starts at the first item");
    }

    private static void controlCharactersInNamesBecomeSpaces() throws IOException {
        File file=temporaryFile();
        SavedSet set=SavedSet.load(file);
        set.add("content://a/1","a\tb\nc","image/jpeg",true);
        SavedSet.write(set.file(),set.serialise());
        check(SavedSet.load(file).get(0).name.equals("a b c"),"tabs and newlines in names are replaced");
    }

    private static void aMissingFileLoadsAsMissing() throws IOException {
        SavedSet set=SavedSet.load(temporaryFile());
        check(set.status()==SavedSet.Status.MISSING,"a file that does not exist loads as missing");
        check(set.size()==0,"a missing file gives an empty set");
    }

    private static void anUnknownHeaderIsUnreadable() throws IOException {
        File future=temporaryFile();
        Files.write(future.toPath(),"glimpse-set 9\nposition 0\nimage/jpeg\ta.jpg\tcontent://a/1\n".getBytes(StandardCharsets.UTF_8));
        SavedSet set=SavedSet.load(future);
        check(set.status()==SavedSet.Status.UNREADABLE,"an unknown version is unreadable");
        check(set.size()==0,"an unreadable file gives an empty set");
        File garbage=temporaryFile();
        Files.write(garbage.toPath(),"garbage".getBytes(StandardCharsets.UTF_8));
        check(SavedSet.load(garbage).status()==SavedSet.Status.UNREADABLE,"a file without a header is unreadable");
    }

    private static void invalidTextIsUnreadable() throws IOException {
        File file=temporaryFile();
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        bytes.write("glimpse-set 1\nposition 0\n".getBytes(StandardCharsets.UTF_8));
        bytes.write(new byte[]{(byte)0xC3,(byte)0x28});
        Files.write(file.toPath(),bytes.toByteArray());
        check(SavedSet.load(file).status()==SavedSet.Status.UNREADABLE,"invalid UTF-8 is unreadable");
    }

    private static void aBadPositionOrEntryLineIsSkipped() throws IOException {
        File file=temporaryFile();
        Files.write(file.toPath(),"glimpse-set 1\nposition x\nnot an entry\nimage/jpeg\ta.jpg\tcontent://a/1\n".getBytes(StandardCharsets.UTF_8));
        SavedSet set=SavedSet.load(file);
        check(set.status()==SavedSet.Status.LOADED,"a damaged line does not make the file unreadable");
        check(set.size()==1,"only the valid entry is kept");
        check(set.position()==0,"an unparsable position starts at the first item");
    }

    private static void aSavedSetLoadsAsLoaded() throws IOException {
        File file=temporaryFile();
        SavedSet set=SavedSet.load(file);
        set.add("content://a/1","one.jpg","image/jpeg",true);
        SavedSet.write(set.file(),set.serialise());
        check(SavedSet.load(file).status()==SavedSet.Status.LOADED,"a saved set loads as loaded");
    }

    private static void clearingReturnsRememberedItemsAndLeavesTheFile() throws IOException {
        File file=temporaryFile();
        SavedSet set=SavedSet.load(file);
        set.add("content://a/1","","image/jpeg",true);
        set.add("content://shared/2","","image/jpeg",false);
        SavedSet.write(set.file(),set.serialise());
        List<String> released=set.clear();
        check(released.equals(List.of("content://a/1")),"only remembered items need releasing");
        check(set.size()==0,"clear empties the set");
        check(file.exists(),"clear leaves the file for the caller to overwrite");
    }

    private static void loneSurrogatesInNamesAreReplaced() throws IOException {
        File file=temporaryFile();
        SavedSet set=SavedSet.load(file);
        set.add("content://a/1","a\uD800b","image/jpeg",true);
        SavedSet.write(set.file(),set.serialise());
        check(SavedSet.load(file).get(0).name.equals("a\uFFFDb"),"a lone surrogate becomes the replacement character");
    }

    private static void loadingManyEntriesIsLinear() throws IOException {
        File file=temporaryFile();
        // Built as lines because adding one at a time copies the ordered list on every add.
        List<String> lines=new ArrayList<>();
        lines.add("glimpse-set 1");
        lines.add("position 0");
        for(int index=0;index<100_000;index++) lines.add("image/jpeg\t\tcontent://a/"+index);
        SavedSet.write(file,lines);
        long started=System.nanoTime();
        SavedSet reloaded=SavedSet.load(file);
        long elapsedMilliseconds=(System.nanoTime()-started)/1_000_000;
        check(reloaded.size()==100_000,"every entry reloads");
        check(elapsedMilliseconds<2_000,"loading 100,000 entries took "+elapsedMilliseconds+" ms");
    }

    private static void removingABatchReturnsItsRememberedItemsAndClampsThePosition() throws IOException {
        File file=temporaryFile();
        SavedSet set=SavedSet.load(file);
        set.add("content://a/1","","image/jpeg",true);
        set.add("content://a/2","","image/jpeg",true);
        set.add("content://shared/3","","image/jpeg",false);
        set.position(2);
        List<String> released=set.remove(List.of("content://a/2","content://shared/3","content://missing/4"));
        check(released.equals(List.of("content://a/2")),"only remembered removed items need releasing");
        check(set.size()==1 && set.get(0).uri.equals("content://a/1"),"removed items are gone");
        check(set.position()==0,"position clamps after removal");
    }

    private static void reconcilingDropsItemsWithoutAccess() throws IOException {
        SavedSet set=SavedSet.load(temporaryFile());
        set.add("content://a/1","","image/jpeg",true);
        set.add("content://a/2","","image/jpeg",true);
        set.add("content://shared/3","","image/jpeg",false);
        int lost=set.reconcile(java.util.Set.of("content://a/1"));
        check(lost==1,"one remembered item lost its access");
        check(set.size()==2 && set.get(0).uri.equals("content://a/1") && set.get(1).uri.equals("content://shared/3"),
                "items without access are dropped, visit-only items are left alone");
    }

    private static void serialisedLinesMatchWhatWriteStores() throws IOException {
        File file=temporaryFile();
        SavedSet set=SavedSet.load(file);
        set.add("content://a/1","one.jpg","image/jpeg",true);
        set.position(0);
        List<String> lines=set.serialise();
        SavedSet.write(file,lines);
        check(SavedSet.load(file).get(0).name.equals("one.jpg"),"written lines load back");
        check(Files.readAllLines(file.toPath(),StandardCharsets.UTF_8).equals(lines),"file holds exactly the serialised lines");
    }

    private static void aCopyChangesIndependently() throws IOException {
        SavedSet set=SavedSet.load(temporaryFile());
        set.add("content://a/1","one.jpg","image/jpeg",true);
        set.add("content://a/2","two.jpg","image/jpeg",true);
        set.position(1);
        SavedSet copy=set.copy();
        check(copy.serialise().equals(set.serialise()),"a copy serialises like the original");
        copy.clear();
        check(copy.size()==0 && set.size()==2 && set.position()==1,"clearing the copy leaves the original");
        set.remove(List.of("content://a/2"));
        check(set.copy().size()==1 && copy.size()==0,"changing the original leaves the copy");
    }

    private static File temporaryFile() throws IOException {
        File file=File.createTempFile("saved-set",".txt");
        if(!file.delete()) throw new IOException("Could not prepare "+file);
        file.deleteOnExit();
        return file;
    }

    private static void check(boolean condition,String description) {
        if(!condition) throw new AssertionError(description);
    }
}
