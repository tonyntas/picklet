package uk.glimpse.viewer;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * The parent's current set. Only references are kept, never picture data. Shared items cannot keep their access
 * after the app closes, so they live for this visit only and are never written to the file.
 */
final class SavedSet {
    static final class Entry {
        final String uri, name, mime;
        final boolean remembered;

        Entry(String uri,String name,String mime,boolean remembered) {
            this.uri=uri;
            this.name=name;
            this.mime=mime;
            this.remembered=remembered;
        }
    }

    private static final String HEADER="glimpse-set 1";
    private static final String POSITION="position ";
    private static final String SEPARATOR="\t";

    private final File file;
    private final LinkedHashMap<String,Entry> entries=new LinkedHashMap<>();
    private List<Entry> ordered=Collections.emptyList();
    private int position;

    private SavedSet(File file) {
        this.file=file;
    }

    static SavedSet load(File file) {
        SavedSet set=new SavedSet(file);
        try {
            List<String> lines=Files.readAllLines(file.toPath(),StandardCharsets.UTF_8);
            if(lines.size()<2 || !HEADER.equals(lines.get(0)) || !lines.get(1).startsWith(POSITION)) return set;
            int savedPosition=Integer.parseInt(lines.get(1).substring(POSITION.length()));
            for(String line : lines.subList(2,lines.size())) {
                String[] fields=line.split(SEPARATOR,3);
                if(fields.length==3 && !fields[2].isEmpty()) set.add(fields[2],fields[1],fields[0],true);
            }
            set.position(savedPosition);
        } catch(IOException|RuntimeException unreadable) {
            set.entries.clear();
            set.reorder();
            set.position=0;
        }
        return set;
    }

    /** Returns 1 when the item is new. Picking an item that was only shared upgrades it to remembered. */
    int add(String uri,String name,String mime,boolean remembered) {
        Entry existing=entries.get(uri);
        if(existing!=null) {
            if(remembered && !existing.remembered) {
                entries.put(uri,new Entry(uri,existing.name,existing.mime,true));
                reorder();
            }
            return 0;
        }
        entries.put(uri,new Entry(uri,clean(name),clean(mime),remembered));
        reorder();
        return 1;
    }

    List<Entry> entries() {
        return ordered;
    }

    int size() {
        return ordered.size();
    }

    Entry get(int index) {
        return ordered.get(index);
    }

    int visitOnlyCount() {
        int count=0;
        for(Entry entry : ordered) if(!entry.remembered) count++;
        return count;
    }

    int position() {
        return position;
    }

    void position(int index) {
        position=Math.max(0,Math.min(index,ordered.size()-1));
    }

    /** Returns the remembered items so the caller can hand their access back to Android. */
    List<String> clear() throws IOException {
        List<String> remembered=new ArrayList<>();
        for(Entry entry : ordered) if(entry.remembered) remembered.add(entry.uri);
        entries.clear();
        reorder();
        position=0;
        Files.deleteIfExists(file.toPath());
        return remembered;
    }

    /** Removes the given items, for example a batch the parent cancelled, and returns the remembered ones. */
    List<String> remove(Collection<String> uris) {
        List<String> released=new ArrayList<>();
        for(String uri : uris) {
            Entry removed=entries.remove(uri);
            if(removed!=null && removed.remembered) released.add(uri);
        }
        reorder();
        position(position);
        return released;
    }

    /** Drops remembered items Android no longer lets the app read, returning how many were lost. */
    int reconcile(Set<String> granted) {
        List<String> lost=new ArrayList<>();
        for(Entry entry : ordered) if(entry.remembered && !granted.contains(entry.uri)) lost.add(entry.uri);
        remove(lost);
        return lost.size();
    }

    void save() throws IOException {
        write(file,serialise());
    }

    File file() {
        return file;
    }

    /** Taken while the set is locked so the slower file write can happen without holding the lock. */
    List<String> serialise() {
        List<String> lines=new ArrayList<>();
        lines.add(HEADER);
        int savedPosition=0, rememberedIndex=0;
        for(int index=0;index<ordered.size();index++) {
            Entry entry=ordered.get(index);
            if(!entry.remembered) continue;
            if(index<=position) savedPosition=rememberedIndex;
            rememberedIndex++;
            lines.add(entry.mime+SEPARATOR+entry.name+SEPARATOR+entry.uri);
        }
        lines.add(1,POSITION+savedPosition);
        return lines;
    }

    static void write(File file,List<String> lines) throws IOException {
        // Writing beside the target and renaming keeps the old set intact if the app dies mid-write.
        Path temporary=file.toPath().resolveSibling(file.getName()+".tmp");
        Files.write(temporary,lines,StandardCharsets.UTF_8);
        Files.move(temporary,file.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
    }

    private void reorder() {
        ordered=Collections.unmodifiableList(new ArrayList<>(entries.values()));
    }

    private static String clean(String value) {
        return value==null?"":value.replaceAll("[\\t\\r\\n]+"," ");
    }
}
