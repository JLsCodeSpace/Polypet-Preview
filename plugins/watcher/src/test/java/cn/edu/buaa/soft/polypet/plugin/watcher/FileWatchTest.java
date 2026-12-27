package cn.edu.buaa.soft.polypet.plugin.watcher;

import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static cn.edu.buaa.soft.polypet.plugin.watcher.FileWatch.Rule.*;
import static cn.edu.buaa.soft.polypet.plugin.watcher.TaskManager.State.*;
import static org.junit.jupiter.api.Assertions.*;

class FileWatchTest {
    @TempDir Path dir;

    @Test void checksExistenceChangeDeletionAndSizeWithoutReadingContent() throws Exception {
        var file=dir.resolve("result.txt");
        var create=new FileWatch(file,APPEAR,0,"");
        var edit=new FileWatch(file,CHANGE,0,"");
        var delete=new FileWatch(file,DELETE,0,"");
        var size=new FileWatch(file,SIZE,1,"");
        assertTrue(create.newId().startsWith("file-"));
        assertEquals(dir,create.folder());
        assertTrue(create.sample("id",0).active());
        assertEquals(LOST,delete.sample("id",0).state());
        assertEquals(LOST,edit.sample("id",0).state());
        Files.write(file,new byte[512]);
        assertEquals(SUCCESS,create.sample("id",1000).state());
        assertTrue(delete.sample("id",1000).active());
        assertTrue(edit.sample("id",1000).active());
        assertEquals(.5,size.sample("id",1000).progress());
        Files.write(file,new byte[1024]);
        assertEquals(SUCCESS,edit.sample("id",2000).state());
        assertEquals(SUCCESS,size.sample("id",2000).state());
        Files.delete(file);
        assertEquals(SUCCESS,delete.sample("id",3000).state());
    }

    @Test void stableRestartsAfterWriteOrReplacement() throws Exception {
        var path=dir.resolve("output");
        var job=new FileWatch(path,STABLE,3,"");
        assertTrue(job.sample("id",0).active());
        Files.writeString(path,"a");
        assertEquals(0,job.sample("id",4000).progress());
        Files.writeString(path,"abc");
        assertEquals(0,job.sample("id",6000).progress());
        assertTrue(job.sample("id",8000).active());
        Files.delete(path);
        assertTrue(job.sample("id",9000).active());
        Files.writeString(path,"abc");
        assertTrue(job.sample("id",10000).active());
        assertEquals(SUCCESS,job.sample("id",13000).state());
    }

    @Test void watchesOnlyNewDirectChildrenAndValidatesInput() throws Exception {
        var job=new FileWatch(dir,EXTENSION,0,".ZIP");
        var old=Files.createFile(dir.resolve("old.zip"));
        assertTrue(job.sample("id",0).active());
        Files.writeString(old,"update");
        Files.createFile(dir.resolve("other.tmp"));
        Files.createFile(Files.createDirectory(dir.resolve("nested.zip")).resolve("inner.zip"));
        assertTrue(job.sample("id",1000).active());
        Files.createFile(dir.resolve("new.ZIP"));
        var row=job.sample("id",2000);
        assertEquals("new.ZIP",row.name());
        assertEquals(SUCCESS,row.state());
        assertThrows(IllegalArgumentException.class,()->new FileWatch(dir,EXTENSION,0,""));
        assertThrows(IllegalArgumentException.class,()->new FileWatch(dir,EXTENSION,0,"*"));
        assertThrows(IllegalArgumentException.class,()->new FileWatch(Path.of(""),SIZE,5,""));
        assertThrows(IllegalArgumentException.class,()->new FileWatch(dir,SIZE,0,""));
        assertThrows(IllegalArgumentException.class,()->new FileWatch(dir,STABLE,-1,""));
    }
}
