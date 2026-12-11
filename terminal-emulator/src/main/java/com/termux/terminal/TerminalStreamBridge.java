package com.termux.terminal;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public interface TerminalStreamBridge {
    void start(int columns, int rows, int cellWidthPixels, int cellHeightPixels) throws IOException;

    InputStream getInputStream();

    OutputStream getOutputStream();

    void resize(int columns, int rows, int cellWidthPixels, int cellHeightPixels);

    int waitFor();

    void close();
}
