package fr.arcadia.arcadiapatchcreate.gametest;

import java.lang.reflect.Field;

final class TestReflection {

    private TestReflection() {
    }

    static Object get(Object target, String publicField) {
        try {
            return target.getClass().getField(publicField).get(target);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }

    static void set(Object target, Class<?> owner, String name, Object value) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
