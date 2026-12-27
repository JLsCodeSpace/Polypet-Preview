package cn.edu.buaa.soft.polypet.plugin.character;

import cn.edu.buaa.soft.polypet.api.service.character.CharacterPack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 角色包的动作表 {@code pack.json}，由 Jackson 按 record 的组件名读取。
 *
 * <p>每一层 record 在构造时校验自己的字段并补默认值，出错时抛出说明原因的 {@link IllegalArgumentException}。
 * 格子是否落在精灵图内，要等读出图片尺寸后由 {@link #checkFits} 检查。行号、列号都从 0 开始。
 *
 * <pre>{@code
 * {
 *   "name": "士小信", "sheet": "spritesheet.png",
 *   "cellWidth": 192, "cellHeight": 208, "baseline": 203,
 *   "actions": {
 *     "idle":      { "loop": true, "ms": 160,
 *                    "frames": [ { "row": 0, "col": 0, "ms": 1000, "blink": { "row": 0, "col": 1 } } ] },
 *     "tap-right": { "loop": true, "frames": [ { "row": 3, "col": 1, "mirror": true } ] }
 *   }
 * }
 * }</pre>
 *
 * @param name       角色的显示名
 * @param sheet      精灵图的文件名，与 {@code pack.json} 在同一目录
 * @param cellWidth  每格宽度（像素）
 * @param cellHeight 每格高度（像素）
 * @param baseline   脚底基线：从格子顶边到脚底的像素数
 * @param actions    动作名到动作的映射，必须包含 {@link #REQUIRED_ACTIONS}
 */
record PackManifest(String name, String sheet, Integer cellWidth, Integer cellHeight, Double baseline,
                    Map<String, ActionSpec> actions) {

    /** {@link CharacterPack} 规定每个角色包都必须提供的动作。 */
    static final List<String> REQUIRED_ACTIONS = List.of(
            CharacterPack.IDLE, CharacterPack.TAP_READY, CharacterPack.TAP_LEFT, CharacterPack.TAP_RIGHT);

    private static final int MAX_CELL_SIZE = 4096;
    private static final Pattern ACTION_NAME = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");
    private static final Pattern FILE_NAME = Pattern.compile("[A-Za-z0-9_-]+(\\.[A-Za-z0-9_-]+)*");

    /**
     * 校验整张动作表。
     *
     * @throws IllegalArgumentException 缺少字段、数值越界、动作名不合规范或缺少必需动作
     */
    PackManifest {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("缺少 name");
        }
        if (sheet == null || !FILE_NAME.matcher(sheet).matches()) {
            throw new IllegalArgumentException("sheet 必须是与 pack.json 同目录的文件名");
        }
        cellWidth = requireCellSize(cellWidth, "cellWidth");
        cellHeight = requireCellSize(cellHeight, "cellHeight");
        if (baseline == null || !(baseline > 0 && baseline <= cellHeight)) {
            throw new IllegalArgumentException("baseline 必须大于 0 且不超过 cellHeight");
        }
        if (actions == null || actions.isEmpty()) {
            throw new IllegalArgumentException("缺少 actions");
        }
        for (Map.Entry<String, ActionSpec> action : actions.entrySet()) {
            if (!ACTION_NAME.matcher(action.getKey()).matches()) {
                throw new IllegalArgumentException("动作名 " + action.getKey() + " 只能由小写字母、数字和连字符组成");
            }
            if (action.getValue() == null) {
                throw new IllegalArgumentException("动作 " + action.getKey() + " 没有内容");
            }
        }
        actions = Map.copyOf(actions);
        List<String> missing = new ArrayList<>();
        for (String required : REQUIRED_ACTIONS) {
            if (!actions.containsKey(required)) {
                missing.add(required);
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("缺少必需的动作：" + String.join("、", missing));
        }
    }

    /**
     * 检查所有动作引用的格子都在精灵图内。
     *
     * @param sheetWidth  精灵图宽度（像素）
     * @param sheetHeight 精灵图高度（像素）
     * @throws IllegalArgumentException 有格子超出精灵图，消息指明动作和格子位置
     */
    void checkFits(double sheetWidth, double sheetHeight) {
        int columns = (int) (sheetWidth / cellWidth);
        int rows = (int) (sheetHeight / cellHeight);
        for (Map.Entry<String, ActionSpec> action : actions.entrySet()) {
            action.getValue().cells()
                    .filter(cell -> cell.row() >= rows || cell.col() >= columns)
                    .findFirst()
                    .ifPresent(cell -> {
                        throw new IllegalArgumentException("动作 " + action.getKey() + " 引用的格子（row " + cell.row()
                                + "，col " + cell.col() + "）超出了精灵图（" + rows + " 行 " + columns + " 列）");
                    });
        }
    }

    private static Integer requireCellSize(Integer size, String field) {
        if (size == null || size <= 0 || size > MAX_CELL_SIZE) {
            throw new IllegalArgumentException(field + " 必须在 1 到 " + MAX_CELL_SIZE + " 之间");
        }
        return size;
    }

    private static Integer requireMillis(Integer millis) {
        if (millis <= 0) {
            throw new IllegalArgumentException("ms 必须为正");
        }
        return millis;
    }

    /**
     * 一个动作。
     *
     * @param loop   是否循环；省略时不循环
     * @param ms     帧的默认时长（毫秒）；省略时为 {@value #DEFAULT_MS}
     * @param frames 帧序列，至少一帧。闭眼帧要么每帧都写，要么都不写，与 {@code Animation} 的约定一致
     */
    record ActionSpec(Boolean loop, Integer ms, List<FrameSpec> frames) {

        /** 动作没有写 {@code ms} 时，每帧默认显示的毫秒数。 */
        static final int DEFAULT_MS = 150;

        /**
         * 补默认值，并把动作的默认时长填进没写 {@code ms} 的帧。
         *
         * @throws IllegalArgumentException 没有帧、时长不为正，或只有部分帧写了闭眼帧
         */
        ActionSpec {
            loop = Boolean.TRUE.equals(loop);
            ms = ms == null ? DEFAULT_MS : requireMillis(ms);
            if (frames == null || frames.isEmpty()) {
                throw new IllegalArgumentException("动作至少要有一帧");
            }
            List<FrameSpec> resolved = new ArrayList<>(frames.size());
            for (FrameSpec frame : frames) {
                if (frame == null) {
                    throw new IllegalArgumentException("帧不能为 null");
                }
                resolved.add(frame.withDefaultMillis(ms));
            }
            long blinking = resolved.stream().filter(frame -> frame.blink() != null).count();
            if (blinking != 0 && blinking != resolved.size()) {
                throw new IllegalArgumentException("闭眼帧要么每帧都写，要么都不写");
            }
            frames = List.copyOf(resolved);
        }

        /** 本动作引用的全部格子，包括闭眼帧。 */
        Stream<Cell> cells() {
            return frames.stream().flatMap(frame -> frame.blink() == null
                    ? Stream.of(frame.cell())
                    : Stream.of(frame.cell(), frame.blink()));
        }
    }

    /**
     * 一帧：精灵图上的一个格子、显示时长，以及同一姿势的闭眼格子。
     *
     * @param row    行号，从 0 开始
     * @param col    列号，从 0 开始
     * @param mirror 是否水平翻转；省略时不翻转
     * @param ms     本帧时长（毫秒）；省略时沿用动作的默认值
     * @param blink  闭眼格子；省略表示没有
     */
    record FrameSpec(Integer row, Integer col, Boolean mirror, Integer ms, Cell blink) {

        /**
         * 校验格子位置和时长。
         *
         * @throws IllegalArgumentException 行号、列号缺失或为负，或时长不为正
         */
        FrameSpec {
            Cell cell = new Cell(row, col, mirror);
            mirror = cell.mirror();
            if (ms != null) {
                requireMillis(ms);
            }
        }

        /** 本帧的格子。 */
        Cell cell() {
            return new Cell(row, col, mirror);
        }

        private FrameSpec withDefaultMillis(int fallback) {
            return ms != null ? this : new FrameSpec(row, col, mirror, fallback, blink);
        }
    }

    /**
     * 精灵图上的一个格子。
     *
     * @param row    行号，从 0 开始
     * @param col    列号，从 0 开始
     * @param mirror 是否水平翻转；省略时不翻转
     */
    record Cell(Integer row, Integer col, Boolean mirror) {

        /**
         * 校验位置并补默认值。
         *
         * @throws IllegalArgumentException 行号、列号缺失或为负
         */
        Cell {
            if (row == null || row < 0 || col == null || col < 0) {
                throw new IllegalArgumentException("格子必须写明不小于 0 的 row 和 col");
            }
            mirror = Boolean.TRUE.equals(mirror);
        }
    }
}
