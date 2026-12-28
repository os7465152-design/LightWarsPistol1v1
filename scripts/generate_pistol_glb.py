"""Build the polished, named tactical pistol model bundled by the Android app."""

import math
import os

import bpy


OUTPUT = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "app",
    "src",
    "main",
    "assets",
    "models",
    "tactical_pistol.glb",
)


def material(name, color, metallic=0.0, roughness=0.5, emission=None):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = (*color, 1.0)
    mat.use_nodes = True
    shader = mat.node_tree.nodes.get("Principled BSDF")
    shader.inputs["Base Color"].default_value = (*color, 1.0)
    shader.inputs["Metallic"].default_value = metallic
    shader.inputs["Roughness"].default_value = roughness
    if emission is not None:
        emission_socket = shader.inputs.get("Emission Color")
        if emission_socket is None:
            emission_socket = shader.inputs.get("Emission")
        if emission_socket is not None:
            emission_socket.default_value = (*emission, 1.0)
        shader.inputs["Emission Strength"].default_value = 2.4
    return mat


GUNMETAL = STEEL = POLYMER = GRIP = BRASS = GLOW = TRACER = AMBER = SMOKE = None
GLOVE = GLOVE_PAD = CUFF = None
RIG = None


def create_materials():
    global GUNMETAL, STEEL, POLYMER, GRIP, BRASS, GLOW, TRACER, AMBER, SMOKE
    global GLOVE, GLOVE_PAD, CUFF
    GUNMETAL = material("Brushed gunmetal steel", (0.18, 0.21, 0.24), 0.9, 0.25)
    STEEL = material("Chamber steel", (0.30, 0.33, 0.35), 0.88, 0.28)
    POLYMER = material("Matte tactical polymer", (0.025, 0.033, 0.038), 0.04, 0.65)
    GRIP = material("Textured grip rubber", (0.012, 0.017, 0.020), 0.0, 0.82)
    BRASS = material("Brass cartridge", (0.68, 0.37, 0.09), 0.78, 0.24)
    GLOW = material("Tritium green", (0.08, 0.85, 0.12), 0.05, 0.2, (0.12, 1.0, 0.15))
    TRACER = material("Golden tracer", (1.0, 0.52, 0.06), 0.1, 0.25, (1.0, 0.46, 0.03))
    AMBER = material("Amber muzzle bloom", (1.0, 0.55, 0.12), 0.0, 0.25, (1.0, 0.46, 0.08))
    SMOKE = material("Muzzle smoke", (0.20, 0.22, 0.23), 0.0, 0.92)
    GLOVE = material("Black tactical glove", (0.018, 0.023, 0.026), 0.0, 0.78)
    GLOVE_PAD = material("Glove armor and seams", (0.075, 0.085, 0.089), 0.08, 0.62)
    CUFF = material("Dark woven cuffs", (0.035, 0.045, 0.050), 0.0, 0.88)


def group(name, location=(0.0, 0.0, 0.0)):
    obj = bpy.data.objects.new(name, None)
    bpy.context.collection.objects.link(obj)
    obj.empty_display_type = "PLAIN_AXES"
    obj.location = location
    if RIG is not None:
        parent_to(obj, RIG)
    return obj


def parent_to(obj, parent):
    obj.parent = parent


def rounded_box(name, parent, location, dimensions, mat, bevel=0.025, subdivisions=1):
    bpy.ops.mesh.primitive_cube_add(size=1, location=(0, 0, 0))
    obj = bpy.context.object
    obj.name = name
    obj.dimensions = dimensions
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    obj.location = location
    parent_to(obj, parent)
    obj.data.materials.append(mat)
    bevel_mod = obj.modifiers.new("Machined radiused edges", "BEVEL")
    bevel_mod.width = bevel
    bevel_mod.segments = 4
    bevel_mod.limit_method = "ANGLE"
    if subdivisions:
        sub = obj.modifiers.new("Smooth surface", "SUBSURF")
        sub.levels = subdivisions
        sub.render_levels = subdivisions
    for face in obj.data.polygons:
        face.use_smooth = True
    obj.modifiers.new("Weighted corner normals", "WEIGHTED_NORMAL")
    return obj


def sphere(name, parent, location, scale, mat, segments=24, rings=16):
    bpy.ops.mesh.primitive_uv_sphere_add(
        segments=segments, ring_count=rings, radius=1, location=(0, 0, 0)
    )
    obj = bpy.context.object
    obj.name = name
    obj.scale = scale
    obj.location = location
    parent_to(obj, parent)
    obj.data.materials.append(mat)
    for face in obj.data.polygons:
        face.use_smooth = True
    return obj


def cylinder(name, parent, location, radius, depth, mat, rotation=(0, 0, 0)):
    bpy.ops.mesh.primitive_cylinder_add(
        vertices=32, radius=radius, depth=depth, location=(0, 0, 0)
    )
    obj = bpy.context.object
    obj.name = name
    obj.location = location
    obj.rotation_euler = rotation
    parent_to(obj, parent)
    obj.data.materials.append(mat)
    bevel_mod = obj.modifiers.new("Soft machined rim", "BEVEL")
    bevel_mod.width = min(radius * 0.18, 0.006)
    bevel_mod.segments = 3
    obj.modifiers.new("Weighted corner normals", "WEIGHTED_NORMAL")
    for face in obj.data.polygons:
        face.use_smooth = True
    return obj


def create_pistol():
    global RIG
    RIG = group("TacticalPistolRig")
    slide = group("TopSlide", (0.0, 0.035, -0.19))
    rounded_box("Slide shell", slide, (0.0, 0.0, 0.0), (0.145, 0.105, 0.42), GUNMETAL, 0.035, 2)
    rounded_box("Slide top bevel", slide, (0.0, 0.053, -0.008), (0.112, 0.018, 0.35), STEEL, 0.008, 1)
    for side in (-1, 1):
        rounded_box("Slide rail", slide, (side * 0.074, -0.014, 0.015), (0.012, 0.024, 0.32), STEEL, 0.005, 1)
        for index in range(7):
            rounded_box(
                "Rear slide serration",
                slide,
                (side * 0.074, 0.004, 0.105 + index * 0.012),
                (0.007, 0.061, 0.0045),
                POLYMER,
                0.002,
                0,
            )

    frame = group("LowerFrame", (0.0, -0.025, -0.145))
    rounded_box("Polymer frame body", frame, (0.0, -0.006, 0.012), (0.132, 0.087, 0.34), POLYMER, 0.032, 2)
    rounded_box("Trigger guard upper", frame, (0.0, -0.068, -0.07), (0.086, 0.012, 0.15), POLYMER, 0.006, 1)
    rounded_box("Frame dust cover", frame, (0.0, -0.026, -0.155), (0.095, 0.055, 0.16), POLYMER, 0.015, 1)
    for side in (-1, 1):
        rounded_box("Accessory rail lug", frame, (side * 0.066, -0.037, -0.15), (0.012, 0.013, 0.11), STEEL, 0.004, 0)
    grip = rounded_box("Ergonomic grip", frame, (0.0, -0.151, 0.09), (0.102, 0.235, 0.135), GRIP, 0.025, 2)
    grip.rotation_euler[0] = math.radians(-8)
    for index in range(8):
        rounded_box(
            "Grip texture rib",
            frame,
            (0.0, -0.084 - index * 0.017, 0.021),
            (0.086, 0.004, 0.005),
            GLOVE_PAD,
            0.002,
            0,
        )

    barrel = group("Barrel", (0.0, 0.012, -0.228))
    cylinder("Inner steel barrel", barrel, (0.0, 0.0, -0.014), 0.027, 0.39, STEEL)
    cylinder("Muzzle crown", barrel, (0.0, 0.0, -0.216), 0.032, 0.012, GUNMETAL)
    cylinder("Bore recess", barrel, (0.0, 0.0, -0.224), 0.019, 0.003, POLYMER)

    trigger = group("Trigger", (0.0, -0.085, -0.084))
    trigger_piece = sphere("Curved trigger shoe", trigger, (0.0, 0.0, 0.0), (0.009, 0.027, 0.045), STEEL)
    trigger_piece.rotation_euler[0] = math.radians(15)

    magazine = group("Magazine", (0.0, -0.218, 0.085))
    rounded_box("Detachable magazine body", magazine, (0.0, 0.0, 0.0), (0.074, 0.16, 0.098), POLYMER, 0.016, 2)
    rounded_box("Magazine witness window", magazine, (0.0, 0.0, 0.051), (0.038, 0.085, 0.004), GUNMETAL, 0.003, 1)
    rounded_box("Magazine floor plate", magazine, (0.0, -0.081, 0.0), (0.087, 0.014, 0.108), GRIP, 0.006, 1)
    for index in range(4):
        y = -0.045 + index * 0.025
        cylinder("Visible brass cartridge", magazine, (0.0, y, -0.01), 0.012, 0.082, BRASS, (math.pi / 2, 0, 0))
        sphere("Bullet nose", magazine, (0.0, y + 0.043, -0.01), (0.011, 0.014, 0.011), BRASS)

    sights = group("TritiumSights")
    parent_to(sights, slide)
    rounded_box("Rear sight", sights, (0.0, 0.057, 0.205), (0.061, 0.021, 0.025), POLYMER, 0.006, 1)
    rounded_box("Front sight", sights, (0.0, 0.057, -0.183), (0.035, 0.021, 0.024), POLYMER, 0.005, 1)
    for side in (-1, 1):
        sphere("Rear tritium dot", sights, (side * 0.016, 0.070, 0.205), (0.005, 0.004, 0.005), GLOW, 16, 12)
    sphere("Front tritium dot", sights, (0.0, 0.070, -0.183), (0.006, 0.004, 0.006), GLOW, 16, 12)

    left = group("LeftGloveHand", (-0.155, -0.29, -0.09))
    sphere("Left glove palm", left, (0.0, 0.0, 0.0), (0.080, 0.090, 0.135), GLOVE)
    for index in range(4):
        sphere(
            "Left armored finger",
            left,
            (0.045, -0.046 + index * 0.026, -0.075),
            (0.025, 0.018, 0.068),
            GLOVE,
        )
        sphere(
            "Left finger knuckle pad",
            left,
            (0.064, -0.046 + index * 0.026, -0.044),
            (0.009, 0.015, 0.018),
            GLOVE_PAD,
            16,
            12,
        )
    sphere("Left glove thumb", left, (0.071, 0.056, -0.015), (0.025, 0.020, 0.075), GLOVE)

    right = group("RightGloveHand", (0.15, -0.30, -0.085))
    sphere("Right glove palm", right, (0.0, 0.0, 0.0), (0.078, 0.088, 0.132), GLOVE)
    for index in range(4):
        sphere(
            "Right armored finger",
            right,
            (-0.043, -0.044 + index * 0.024, -0.075),
            (0.024, 0.017, 0.067),
            GLOVE,
        )
    sphere("Right glove thumb", right, (-0.068, 0.052, -0.020), (0.024, 0.019, 0.073), GLOVE)

    sleeves = group("Sleeves", (0.0, -0.40, 0.025))
    for side in (-1, 1):
        cuff = rounded_box(
            "Ribbed dark cuff",
            sleeves,
            (side * 0.145, -0.006, 0.0),
            (0.118, 0.115, 0.17),
            CUFF,
            0.035,
            2,
        )
        cuff.rotation_euler[0] = math.radians(-9)
        forearm = sphere(
            "Gloved forearm extending below viewport",
            sleeves,
            (side * 0.17, -0.135, 0.0),
            (0.115, 0.22, 0.16),
            GLOVE,
        )
        forearm.rotation_euler[0] = math.radians(-8)

    casing = group("EjectedShell", (0.095, 0.020, -0.155))
    casing.scale = (0.0, 0.0, 0.0)
    cylinder("Brass casing", casing, (0.0, 0.0, 0.0), 0.009, 0.045, BRASS)
    tracer = group("BulletTracer", (0.0, 0.045, -0.41))
    tracer.scale = (0.0, 0.0, 0.0)
    rounded_box("Golden tracer core", tracer, (0.0, 0.0, 0.0), (0.006, 0.006, 0.095), TRACER, 0.003, 1)
    bloom = group("MuzzleBloom", (0.0, 0.045, -0.405))
    bloom.scale = (0.0, 0.0, 0.0)
    sphere("Amber flash core", bloom, (0.0, 0.0, 0.0), (0.018, 0.018, 0.032), AMBER)
    smoke = group("MuzzleSmoke", (0.0, 0.045, -0.41))
    smoke.scale = (0.0, 0.0, 0.0)
    sphere("Smoke puff", smoke, (0.0, 0.0, 0.0), (0.028, 0.028, 0.028), SMOKE)

    return slide, magazine, left, casing, tracer, bloom, smoke


def animate(obj, name, keyframes):
    action = bpy.data.actions.new(name)
    obj.animation_data_create()
    obj.animation_data.action = action
    for frame, location, rotation, scale in keyframes:
        obj.location = location
        obj.rotation_euler = rotation
        obj.scale = scale
        obj.keyframe_insert(data_path="location", frame=frame)
        obj.keyframe_insert(data_path="rotation_euler", frame=frame)
        obj.keyframe_insert(data_path="scale", frame=frame)
    return action


def create_animations(parts):
    slide, magazine, left_hand, casing, tracer, bloom, smoke = parts
    fps = bpy.context.scene.render.fps
    frame = lambda seconds: 1 + round(seconds * fps)
    slide_rest = tuple(slide.location)
    mag_rest = tuple(magazine.location)
    hand_rest = tuple(left_hand.location)
    casing_rest = tuple(casing.location)
    zero_rotation = (0.0, 0.0, 0.0)
    unit_scale = (1.0, 1.0, 1.0)
    hidden_scale = (0.0, 0.0, 0.0)

    animate(
        slide,
        "FireSlide",
        [
            (1, slide_rest, zero_rotation, unit_scale),
            (2, (slide_rest[0], slide_rest[1], slide_rest[2] + 0.045), zero_rotation, unit_scale),
            (frame(0.066), slide_rest, zero_rotation, unit_scale),
        ],
    )
    animate(
        casing,
        "ShellEject",
        [
            (1, casing_rest, zero_rotation, hidden_scale),
            (2, casing_rest, zero_rotation, unit_scale),
            (frame(0.12), (0.20, 0.06, -0.12), (1.2, 0.5, 1.8), unit_scale),
            (frame(0.40), (0.32, -0.16, -0.02), (4.4, 1.8, 6.0), hidden_scale),
        ],
    )
    animate(
        tracer,
        "GoldenTracer",
        [
            (1, tuple(tracer.location), zero_rotation, hidden_scale),
            (2, tuple(tracer.location), zero_rotation, unit_scale),
            (frame(0.075), (0.0, 0.045, -0.95), zero_rotation, hidden_scale),
        ],
    )
    animate(
        bloom,
        "MuzzleFlash",
        [
            (1, tuple(bloom.location), zero_rotation, hidden_scale),
            (2, tuple(bloom.location), zero_rotation, unit_scale),
            (frame(0.035), tuple(bloom.location), zero_rotation, hidden_scale),
        ],
    )
    animate(
        smoke,
        "MuzzleSmoke",
        [
            (1, tuple(smoke.location), zero_rotation, hidden_scale),
            (frame(0.035), tuple(smoke.location), zero_rotation, (0.6, 0.6, 0.6)),
            (frame(0.42), (0.025, 0.07, -0.47), zero_rotation, (1.3, 1.3, 1.3)),
        ],
    )
    animate(
        magazine,
        "ReloadMagazine",
        [
            (1, mag_rest, zero_rotation, unit_scale),
            (frame(0.45), (mag_rest[0], mag_rest[1] - 0.20, mag_rest[2]), zero_rotation, unit_scale),
            (frame(0.70), (mag_rest[0], mag_rest[1] - 0.20, mag_rest[2]), zero_rotation, unit_scale),
            (frame(0.84), (mag_rest[0], mag_rest[1] - 0.015, mag_rest[2]), zero_rotation, unit_scale),
            (frame(0.90), mag_rest, zero_rotation, unit_scale),
            (frame(1.30), mag_rest, zero_rotation, unit_scale),
        ],
    )
    animate(
        left_hand,
        "ReloadSupportHand",
        [
            (1, hand_rest, zero_rotation, unit_scale),
            (frame(0.45), hand_rest, zero_rotation, unit_scale),
            (frame(0.70), (0.0, -0.20, 0.02), zero_rotation, unit_scale),
            (frame(0.90), (0.0, -0.20, 0.02), zero_rotation, unit_scale),
            (frame(1.02), (0.0, 0.07, -0.18), zero_rotation, unit_scale),
            (frame(1.12), (0.0, 0.07, -0.22), zero_rotation, unit_scale),
            (frame(1.30), hand_rest, zero_rotation, unit_scale),
        ],
    )
    animate(
        slide,
        "ReloadSlideRack",
        [
            (1, slide_rest, zero_rotation, unit_scale),
            (frame(0.90), slide_rest, zero_rotation, unit_scale),
            (frame(1.12), (slide_rest[0], slide_rest[1], slide_rest[2] + 0.055), zero_rotation, unit_scale),
            (frame(1.16), slide_rest, zero_rotation, unit_scale),
            (frame(1.30), slide_rest, zero_rotation, unit_scale),
        ],
    )


def configure_scene():
    bpy.ops.object.select_all(action="SELECT")
    bpy.ops.object.delete(use_global=False)
    for block in bpy.data.materials:
        bpy.data.materials.remove(block)
    create_materials()
    parts = create_pistol()
    bpy.context.scene.render.fps = 60
    create_animations(parts)
    bpy.context.scene.frame_set(1)
    bpy.ops.object.select_all(action="SELECT")
    bpy.context.view_layer.objects.active = bpy.context.selected_objects[0]
    os.makedirs(os.path.dirname(OUTPUT), exist_ok=True)


def export():
    bpy.ops.export_scene.gltf(
        filepath=OUTPUT,
        export_format="GLB",
        use_selection=True,
        export_apply=True,
        export_yup=True,
        export_materials="EXPORT",
        export_animations=True,
        export_animation_mode="ACTIONS",
    )
    print("Wrote tactical pistol GLB:", OUTPUT)


if __name__ == "__main__":
    configure_scene()
    export()
