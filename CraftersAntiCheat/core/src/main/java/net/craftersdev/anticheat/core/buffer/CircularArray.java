package net.craftersdev.anticheat.core.buffer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

public class CircularArray<T> {

    private final Object[] array;
    private final int capacity;
    private final AtomicInteger tail = new AtomicInteger(0);
    private final ReentrantLock lock = new ReentrantLock();

    public CircularArray(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("Capacity must be positive");
        }
        this.capacity = capacity;
        this.array = new Object[capacity];
    }

    public void add(T item) {
        lock.lock();
        try {
            int index = tail.getAndUpdate(i -> (i + 1) % capacity);
            array[index] = item;
        } finally {
            lock.unlock();
        }
    }

    @SuppressWarnings("unchecked")
    public T get(int index) {
        lock.lock();
        try {
            if (index < 0 || index >= capacity) {
                throw new IndexOutOfBoundsException("Index: " + index + ", Capacity: " + capacity);
            }
            int actualIndex = (tail.get() - 1 - index + capacity) % capacity;
            if (actualIndex < 0) {
                actualIndex += capacity;
            }
            return (T) array[actualIndex];
        } finally {
            lock.unlock();
        }
    }

    public int size() {
        lock.lock();
        try {
            int count = 0;
            for (Object o : array) {
                if (o != null) {
                    count++;
                }
            }
            return count;
        } finally {
            lock.unlock();
        }
    }

    public int capacity() {
        return capacity;
    }

    public void clear() {
        lock.lock();
        try {
            for (int i = 0; i < capacity; i++) {
                array[i] = null;
            }
            tail.set(0);
        } finally {
            lock.unlock();
        }
    }

    @SuppressWarnings("unchecked")
    public List<T> asList() {
        lock.lock();
        try {
            List<T> list = new ArrayList<>(capacity);
            int currentTail = tail.get();
            for (int i = 0; i < capacity; i++) {
                int idx = (currentTail - 1 - i + capacity) % capacity;
                if (idx < 0) {
                    idx += capacity;
                }
                Object item = array[idx];
                if (item != null) {
                    list.add((T) item);
                }
            }
            return list;
        } finally {
            lock.unlock();
        }
    }
}
