/*
 * This file is part of lanterna (https://github.com/mabe02/lanterna).
 *
 * lanterna is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 *
 * Copyright (C) 2026 Sami Kallio
 */
package com.googlecode.lanterna.terminal.swing;

import com.googlecode.lanterna.TerminalSize;
import com.googlecode.lanterna.TextCharacter;
import com.googlecode.lanterna.TextColor;
import org.junit.Test;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;

public class GraphicalTerminalImplementationTest {
    @Test
    public void allocatesBackBufferAtDeviceDensity() throws Exception {
        TestImplementation terminal = new TestImplementation(80, 24, 1.25, 1.25);

        terminal.flush();

        BufferedImage buffer = getBackBuffer(terminal);
        assertEquals(100, buffer.getWidth());
        assertEquals(30, buffer.getHeight());
    }

    @Test
    public void allocatesBackBufferWithIndependentAxisDensities() throws Exception {
        TestImplementation terminal = new TestImplementation(80, 24, 1.25, 1.5);

        terminal.flush();

        BufferedImage buffer = getBackBuffer(terminal);
        assertEquals(100, buffer.getWidth());
        assertEquals(36, buffer.getHeight());
    }

    @Test
    public void rebuildsBackBufferWhenDeviceDensityChanges() throws Exception {
        TestImplementation terminal = new TestImplementation(80, 24, 1.0, 1.0);
        terminal.flush();
        BufferedImage original = getBackBuffer(terminal);

        terminal.setScale(1.25, 1.25);
        terminal.flush();

        BufferedImage rebuilt = getBackBuffer(terminal);
        assertNotSame(original, rebuilt);
        assertEquals(100, rebuilt.getWidth());
        assertEquals(30, rebuilt.getHeight());
    }

    @Test
    public void rendersCharactersUsingDeviceDensityWithoutChangingLogicalMetrics() throws Exception {
        TestImplementation terminal = new TestImplementation(80, 24, 1.25, 1.25);
        TerminalSize originalSize = terminal.getTerminalSize();
        terminal.setCursorPosition(0, 0);
        terminal.setBackgroundColor(new TextColor.RGB(255, 0, 0));
        terminal.putCharacter(' ');

        terminal.flush();

        BufferedImage buffer = getBackBuffer(terminal);
        assertEquals(0xffff0000, buffer.getRGB(11, 21));
        assertEquals(originalSize, terminal.getTerminalSize());
        assertEquals(10, terminal.getFontWidth());
        assertEquals(20, terminal.getFontHeight());
    }

    @Test
    @SuppressWarnings("deprecation")
    public void clearsEntireDeviceSizedBackBuffer() throws Exception {
        TestImplementation terminal = new TestImplementation(80, 24, 1.25, 1.25);
        terminal.flush();
        int clearedColor = TerminalEmulatorColorConfiguration.getDefault()
                .toAWTColor(TextColor.ANSI.DEFAULT, false, false).getRGB();
        terminal.setCursorPosition(0, 0);
        terminal.setBackgroundColor(new TextColor.RGB(255, 0, 0));
        terminal.putCharacter(' ');
        terminal.flush();
        assertEquals(0xffff0000, getBackBuffer(terminal).getRGB(11, 24));

        terminal.clearScreen();

        assertEquals(clearedColor, getBackBuffer(terminal).getRGB(11, 24));
    }

    @Test
    public void scrollsUsingDevicePixelOffsets() throws Exception {
        TestScrollController scrollController = new TestScrollController();
        TestImplementation terminal = new TestImplementation(800, 480, 1.25, 1.25, scrollController, new TerminalSize(80, 24));
        for(int row = 0; row < 24; row++) {
            int color = row == 0 ? 0xffff0000 : row == 1 ? 0xff00ff00 : 0xff000000 | (row * 10);
            for(int column = 0; column < 80; column++) {
                terminal.setCursorPosition(column, row);
                terminal.setBackgroundColor(new TextColor.RGB(
                        (color >> 16) & 0xff, (color >> 8) & 0xff, color & 0xff));
                terminal.putCharacter(' ');
            }
        }
        terminal.setCursorPosition(0, 1);
        terminal.flush();
        paintTerminal(terminal);
        assertEquals(0xffff0000, getBackBuffer(terminal).getRGB(50, 1));

        scrollController.scrollingOffset = 20;
        terminal.flush();

        assertEquals(0xff00ff00, getBackBuffer(terminal).getRGB(50, 1));

        scrollController.scrollingOffset = 0;
        terminal.flush();

        assertEquals(0xffff0000, getBackBuffer(terminal).getRGB(50, 1));
        // Reverse scrolling dirties rows 0 and 1; row 4 proves the device-pixel copy itself.
        assertEquals(0xff000028, getBackBuffer(terminal).getRGB(50, 100));
    }

    @Test
    public void presentsDeviceBufferAtFractionalScaleWithClip() throws Exception {
        TestImplementation terminal = new TestImplementation(800, 480, 1.25, 1.25,
                new TerminalScrollController.Null(), new TerminalSize(80, 24));
        for(int row = 0; row < 24; row++) {
            for(int column = 0; column < 80; column++) {
                int color = column == 5 && row == 2 ? 0xff00ff00 :
                        column == 10 && row == 3 ? 0xff0000ff : 0xffff0000;
                terminal.setCursorPosition(column, row);
                terminal.setBackgroundColor(new TextColor.RGB(
                        (color >> 16) & 0xff, (color >> 8) & 0xff, color & 0xff));
                terminal.putCharacter(' ');
            }
        }
        terminal.setCursorPosition(0, 0);
        terminal.flush();
        BufferedImage expected = getBackBuffer(terminal);
        BufferedImage output = new BufferedImage(expected.getWidth(), expected.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = output.createGraphics();
        graphics.scale(1.25, 1.25);
        graphics.setClip(20, 20, 200, 200);

        terminal.paintComponent(graphics);

        assertEquals(expected.getRGB(64, 52), output.getRGB(64, 52));
        assertEquals(expected.getRGB(150, 100), output.getRGB(150, 100));
    }

    @Test
    public void paintRedrawsWhenDensityChangesAfterIdentityPaint() throws Exception {
        TestImplementation terminal = new TestImplementation(800, 480, 1.0, 1.0,
                new TerminalScrollController.Null(), new TerminalSize(80, 24));
        terminal.setCursorPosition(0, 0);
        terminal.setBackgroundColor(new TextColor.RGB(255, 0, 0));
        terminal.putCharacter(' ');
        terminal.flush();
        paintTerminal(terminal);
        BufferedImage original = getBackBuffer(terminal);

        terminal.setScale(1.25, 1.25);
        paintTerminal(terminal);

        assertNotSame(original, getBackBuffer(terminal));
        assertEquals(0xffff0000, getBackBuffer(terminal).getRGB(11, 21));
    }

    private static void paintTerminal(TestImplementation terminal) {
        BufferedImage output = new BufferedImage(
                (int)Math.ceil(terminal.width * terminal.scaleX),
                (int)Math.ceil(terminal.height * terminal.scaleY),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = output.createGraphics();
        graphics.scale(terminal.scaleX, terminal.scaleY);
        terminal.paintComponent(graphics);
    }

    private static BufferedImage getBackBuffer(GraphicalTerminalImplementation terminal) throws Exception {
        Field field = GraphicalTerminalImplementation.class.getDeclaredField("backbuffer");
        field.setAccessible(true);
        return (BufferedImage) field.get(terminal);
    }

    private static final class TestImplementation extends GraphicalTerminalImplementation {
        private final int width;
        private final int height;
        private double scaleX;
        private double scaleY;

        private TestImplementation(int width, int height, double scaleX, double scaleY) {
            this(width, height, scaleX, scaleY, new TerminalScrollController.Null());
        }

        private TestImplementation(int width, int height, double scaleX, double scaleY,
                                   TerminalScrollController scrollController) {
            this(width, height, scaleX, scaleY, scrollController, new TerminalSize(80, 24));
        }

        private TestImplementation(int width, int height, double scaleX, double scaleY,
                                   TerminalScrollController scrollController, TerminalSize initialSize) {
            super(initialSize,
                    TerminalEmulatorDeviceConfiguration.getDefault(),
                    TerminalEmulatorColorConfiguration.getDefault(),
                    scrollController);
            this.width = width;
            this.height = height;
            this.scaleX = scaleX;
            this.scaleY = scaleY;
        }

        void setScale(double scaleX, double scaleY) {
            this.scaleX = scaleX;
            this.scaleY = scaleY;
        }

        AffineTransform getDeviceTransform() {
            return AffineTransform.getScaleInstance(scaleX, scaleY);
        }

        @Override
        int getFontHeight() {
            return 20;
        }

        @Override
        int getFontWidth() {
            return 10;
        }

        @Override
        int getHeight() {
            return height;
        }

        @Override
        int getWidth() {
            return width;
        }

        @Override
        Font getFontForCharacter(TextCharacter character) {
            return new Font("Monospaced", Font.PLAIN, 12);
        }

        @Override
        boolean isTextAntiAliased() {
            return false;
        }

        @Override
        void repaint() {
        }
    }

    private static final class TestScrollController implements TerminalScrollController {
        private int scrollingOffset;

        @Override
        public void updateModel(int totalSize, int screenSize) {
        }

        @Override
        public int getScrollingOffset() {
            return scrollingOffset;
        }
    }
}
