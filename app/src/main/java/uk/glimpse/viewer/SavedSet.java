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

    enum Status { MISSING, LOADED, UNREADABLE }

    private static final String HEADER="glimpse-set 1";
    private static final String POSITION="position ";
    private static final String SEPARATOR="\t";
    private static final char REPLACEMENT_CHARACTER='\uFFFD';

    private final File file;
    private final Status status;
    private final LinkedHashMap<String,Entry> entries=new LinkedHashMap<>();
    private List<Entry> ordered=Collections.emptyList();
    private int position;

    private SavedSet(File file,Status status) {
        this.file=file;
        this.status=status;
    }

    static SavedSet load(File file) {
        List<String> lines;
        try {
            lines=Files.readAllLines(file.toPath(),StandardCharsets.UTF_8);
        } catch(NoSuchFileException missing) {
            return new SavedSet(file,Status.MISSING);
        } catch(IOException unreadable) {
            return new SavedSet(file,Status.UNREADABLE);
        }
        if(lines.isEmpty() || !HEADER.equals(lines.get(0))) return new SavedSet(file,Status.UNREADABLE);
        SavedSet set=new SavedSet(file,Status.LOADED);
        for(String line : lines.subList(Math.min(2,lines.size()),lines.size())) {
            String[] fields=line.split(SEPARATOR,3);
            if(fields.length!=3 || fields[2].isEmpty()) continue;
            String uri=fields[2];
            if(!set.entries.containsKey(uri)) set.entries.put(uri,new Entry(uri,clean(fields[1]),clean(fields[0]),true));
        }
        set.reorder();
        set.position(lines.size()>1?savedPosition(lines.get(1)):0);
        return set;
    }

    private static int savedPosition(String line) {
        if(!line.startsWith(POSITION)) return 0;
        try {
            return Integer.parseInt(line.substring(POSITION.length()));
        } catch(NumberFormatException unparsable) {
            return 0;
        }
    }

    Status status() {
        return status;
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

    /**
     * Returns the remembered items so the caller can hand their access back to Android. The file is left as it was,
     * so the caller must save afterwards.
     */
    List<String> clear() {
        List<String> remembered=new ArrayList<>();
        for(Entry entry : ordered) if(entry.remembered) remembered.add(entry.uri);
        entries.clear();
        reorder();
        position=0;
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

    /** Lets a change be written to the file before it is applied, so a failed write leaves this set as it was. */
    SavedSet copy() {
        SavedSet copy=new SavedSet(file,status);
        copy.entries.putAll(entries);
        copy.ordered=ordered;
        copy.position=position;
        return copy;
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
        if(value==null) return "";
        // The UTF-8 encoder refuses unpaired surrogates, so one odd file name would make the whole set unsaveable.
        StringBuilder cleaned=new StringBuilder(value.length());
        for(int index=0;index<value.length();index++) {
            char character=value.charAt(index);
            boolean pairStarts=Character.isHighSurrogate(character) && index+1<value.length()
                    && Character.isLowSurrogate(value.charAt(index+1));
            if(pairStarts) cleaned.append(character).append(value.charAt(++index));
            else if(Character.isSurrogate(character)) cleaned.append(REPLACEMENT_CHARACTER);
            else cleaned.append(character);
        }
        return cleaned.toString().replaceAll("[\\t\\r\\n]+"," ");
    }
}
