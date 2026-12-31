package dev.ugphoto.bridge;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Cache class metadata, never media, model instances, Activities or sessions. */
public final class RotationReflection {
    private static final Map<Class<?>,Map<String,List<Method>>> methods=new ConcurrentHashMap<>();
    private static final Map<Class<?>,Map<String,Field>> fields=new ConcurrentHashMap<>();
    private static final Map<Class<?>,Field[]> bindings=new ConcurrentHashMap<>();
    private RotationReflection() { }
    public static Object call(Object target,String name,Object... args) throws Exception {
        Map<String,List<Method>> table=methods.computeIfAbsent(target.getClass(),type->{
            Map<String,List<Method>> result=new HashMap<>();
            for(Method method:type.getMethods())
                result.computeIfAbsent(method.getName(),key->new ArrayList<>()).add(method);
            return result;
        });
        List<Method> candidates=table.get(name);
        if(candidates!=null)for(Method method:candidates) {
            if(method.getParameterCount()!=args.length)continue;
            try {return method.invoke(target,args);}catch(IllegalArgumentException ignored) { }
        }
        throw new NoSuchMethodException(name);
    }
    public static Field field(Object target,String name) throws Exception {
        Map<String,Field> table=fields.computeIfAbsent(target.getClass(),type->new ConcurrentHashMap<>());
        Field cached=table.get(name);if(cached!=null)return cached;
        for(Class<?> type=target.getClass();type!=null;type=type.getSuperclass()) {
            try {
                Field result=type.getDeclaredField(name);result.setAccessible(true);table.put(name,result);return result;
            } catch(NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }
    public static Field[] bindingFields(Object binding) {
        return bindings.computeIfAbsent(binding.getClass(),Class::getFields);
    }
}
