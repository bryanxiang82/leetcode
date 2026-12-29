// 875. Koko Eating Bananas
// https://leetcode.com/problems/koko-eating-bananas/

import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        int[] piles = {3,6,7,11};
        int h = 8;
        System.out.println(s.minEatingSpeed(piles, h));
    }
    public int minEatingSpeed(int[] piles, int h) {
        if(piles == null || piles.length == 0 || h <=0) return 0;
        int left = 1;
        int right = Arrays.stream(piles).max().getAsInt();
        while(left < right){
            int mid = left + (right - left) / 2;
            if(canEatAll(piles, h, mid)){
                right = mid;
            }else{
                left = mid + 1;
            }
        }
        return left;
    }
    private boolean canEatAll(int[] piles, int h, int speed){
        long time = 0;
        for(int pile : piles){
            time += (pile + speed - 1) / speed;
            if(time > h) return false;
        }
        return time <= h;
    }
}
