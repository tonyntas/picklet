package uk.glimpse.viewer;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

public final class SavedSetTest {
    public static void main(String[] arguments) throws Exception {
        addingTheSameItemTwiceKeepsOneEntry();
        onlyRememberedEntriesSurviveAReload();
        aVisitOnlyEntryAddedAgainFromThePickerIsRemembered();
        positionReloadsAndClampsToRememberedEntries();
        controlCharactersInNamesBecomeSpaces();
        aCorruptFileLoadsAsAnEmptySet();
        clearingReturnsRememberedItemsAndDeletesTheFile();
        removingABatchReturnsItsRememberedItemsAndClampsThePosition();
        reconcilingDropsItemsWithoutAccess();
        serialisedLinesMatchWhatSaveWrites();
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
        set.save();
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
        set.save();
        check(SavedSet.load(file).size()==1,"upgraded entry survives a reload");
    }

    private static void positionReloadsAndClampsToRememberedEntries() throws IOException {
        File file=temporaryFile();
        SavedSet set=SavedSet.load(file);
        for(int i=0;i<10;i++) set.add("content://a/"+i,"","image/jpeg",true);
        for(int i=0;i<5;i++) set.add("content://shared/"+i,"","image/jpeg",false);
        set.position(7);
        set.save();
        check(SavedSet.load(file).position()==7,"position within remembered entries reloads");
        set.position(12);
        set.save();
        check(SavedSet.load(file).position()==9,"position beyond remembered entries clamps to the last");
        check(SavedSet.load(temporaryFile()).position()==0,"empty set starts at the first item");
    }

    private static void controlCharactersInNamesBecomeSpaces() throws IOException {
        File file=temporaryFile();
        SavedSet set=SavedSet.load(file);
        set.add("content://a/1","a\tb\nc","image/jpeg",true);
        set.save();
        check(SavedSet.load(file).get(0).name.equals("a b c"),"tabs and newlines in names are replaced");
    }

    private static void aCorruptFileLoadsAsAnEmptySet() throws IOException {
        File file=temporaryFile();
        Files.write(file.toPath(),"garbage".getBytes(StandardCharsets.UTF_8));
        check(SavedSet.load(file).size()==0,"corrupt file gives an empty set");
    }

    private static void clearingReturnsRememberedItemsAndDeletesTheFile() throws IOException {
        File file=temporaryFile();
        SavedSet set=SavedSet.load(file);
        set.add("content://a/1","","image/jpeg",true);
        set.add("content://shared/2","","image/jpeg",false);
        set.save();
        List<String> released=set.clear();
        check(released.equals(List.of("content://a/1")),"only remembered items need releasing");
        check(set.size()==0 && !file.exists(),"clear empties the set and deletes the file");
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

    private static void serialisedLinesMatchWhatSaveWrites() throws IOException {
        File file=temporaryFile();
        SavedSet set=SavedSet.load(file);
        set.add("content://a/1","one.jpg","image/jpeg",true);
        set.position(0);
        List<String> lines=set.serialise();
        SavedSet.write(file,lines);
        check(SavedSet.load(file).get(0).name.equals("one.jpg"),"written lines load back");
        check(Files.readAllLines(file.toPath(),StandardCharsets.UTF_8).equals(lines),"file holds exactly the serialised lines");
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
