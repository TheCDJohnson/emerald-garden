package desktop;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;

/** Lets a script use the program, for trying it without anyone at the computer: -Deg.remote=FOLDER. It writes lines into the file "do" there. */
final class Remote {
    static void start() {
        String folder = System.getProperty("eg.remote");
        if (folder == null) return;
        Path todo = Path.of(folder, "do"), mine = Path.of(folder, "do." + ProcessHandle.current().pid());
        Thread t = new Thread(() -> {
            while (true) try {
                Thread.sleep(30);
                if (!Desktop.inFront() || !Files.exists(todo)) continue;
                // One line at a time, and the rest goes back at once: a line may give the window to another process, or take it back.
                Files.move(todo, mine, StandardCopyOption.REPLACE_EXISTING);
                List<String> lines = Files.readAllLines(mine);
                Files.write(mine, lines.subList(Math.min(1, lines.size()), lines.size()));
                if (lines.size() > 1) Files.move(mine, todo, StandardCopyOption.REPLACE_EXISTING); else Files.delete(mine);
                if (lines.isEmpty()) continue;
                String[] w = lines.get(0).trim().split(" ");
                if (w[0].equals("wait")) Thread.sleep(Long.parseLong(w[1])); else Desktop.remote(w);
            } catch (InterruptedException | IOException e) { }
        }, "remote");
        t.setDaemon(true);
        t.start();
    }
}
