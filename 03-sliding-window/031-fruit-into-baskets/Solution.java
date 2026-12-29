// 904. Fruit Into Baskets
// https://leetcode.com/problems/fruit-into-baskets/

import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        int[] fruits = {1,2,1};
        System.out.println(s.totalFruit(fruits));
    }

    public int totalFruit(int[] fruits) {
        if(fruits == null || fruits.length == 0) return 0;
        int left = 0;
        int right = 0;
        int maxFruits = 0;
        Map<Integer, Integer> fruitCount = new HashMap<>();
        while(right < fruits.length){
            fruitCount.put(fruits[right], fruitCount.getOrDefault(fruits[right], 0) + 1);
            while(fruitCount.size() > 2){
                fruitCount.put(fruits[left], fruitCount.get(fruits[left]) - 1);
                if(fruitCount.get(fruits[left]) == 0) {
                    fruitCount.remove(fruits[left]);
                }
                left ++;
            }
            maxFruits = Math.max(maxFruits, right - left + 1);
            right++;
        }
        return maxFruits;
    }
}
