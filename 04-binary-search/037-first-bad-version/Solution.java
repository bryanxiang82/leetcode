// 278. First Bad Version
// https://leetcode.com/problems/first-bad-version/

import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        int n = 5;
        int bad = 4;
        System.out.println(s.firstBadVersion(n, bad));
    }
    public int firstBadVersion(int n, int bad) {
        if(n <= 0 || bad <= 0) return 0;
        int left = 1;
        int right = n;
        while(left < right){
            int mid = left + (right - left) / 2;
            if(isBadVersion(mid,bad)){
                right = mid;
            }else{
                left = mid + 1;
            }
        }
        return left;
    }
    private boolean isBadVersion(int version, int bad){
        return version >= bad;
    }
}
